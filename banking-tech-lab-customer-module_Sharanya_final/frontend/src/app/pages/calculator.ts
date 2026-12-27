import { DatePipe, DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { CalcApi } from '../core/calc-api.service';
import { CalcInterestType, CategoryInfo, CompoundingFrequency, FdCalculationRequest, FdCalculationResponse, CalcProductInfo, TermUnit } from '../core/calc.models';
import { errorMessage } from '../core/errors';
import { amountStep, formatMoney, minorUnits } from '../core/money';

interface FormModel {
  principal: number | null;
  termValue: number | null;
  termUnit: TermUnit;
  baseRate: number | null;
  interestType: CalcInterestType;
  compoundingFrequency: CompoundingFrequency;
  productCode: string;
}

const TERM_LIMITS: Record<TermUnit, { min: number; max: number }> = {
  DAYS: { min: 7, max: 3650 },
  MONTHS: { min: 1, max: 120 },
  YEARS: { min: 1, max: 10 },
};

export interface AmountLimits { min: number | null; max: number | null; }
/** The calculator's own limits, used with built-in rates (in rupees). */
const RUPEE_LIMITS: AmountLimits = { min: 1000, max: 100000000 };

/**
 * The deposit amount checked the way the calculator service checks it: at most the currency's decimals
 * (1000.5 JPY is not an amount), and within the product's limits, or the rupee limits without a product.
 */
export function principalError(principal: number | null, currency: string, limits: AmountLimits): string | null {
  if (principal === null || (principal as unknown) === '') { return 'Enter the deposit amount'; }
  const rupees = limits === RUPEE_LIMITS;
  if (limits.min != null && principal < limits.min) {
    return rupees ? 'The minimum deposit is ₹1,000' : `The minimum deposit is ${formatMoney(limits.min, currency)}`;
  }
  if (limits.max != null && principal > limits.max) {
    return rupees ? 'The maximum deposit is ₹10,00,00,000 (10 crore)' : `The maximum deposit is ${formatMoney(limits.max, currency)}`;
  }
  const decimals = minorUnits(currency);
  const given = (String(principal).split('.')[1] ?? '').length;
  if (given > decimals) {
    if (currency === 'INR') { return 'Use at most 2 decimal places (paise)'; }
    return decimals === 0 ? `${currency} amounts can't have decimals` : `Use at most ${decimals} decimal places`;
  }
  return null;
}

function defaultModel(): FormModel {
  return { principal: null, termValue: 12, termUnit: 'MONTHS', baseRate: 6.5, interestType: 'COMPOUND', compoundingFrequency: 'QUARTERLY', productCode: '' };
}

/**
 * FD calculator, open to guests and every role. Ported from the calculator's own Angular app: the category
 * add-ons, the cap, the product or base-rate choice and the report all follow the same rules as the backend.
 * A signed-in customer's categories come from their profile and only they can save a report; everyone else
 * ticks categories (the backend answers REQUEST mode for them).
 */
/** Categories that can't be chosen together (one real person is only one of each group). */
const EXCLUSIVE: string[][] = [['SENIOR', 'SUPER_SENIOR'], ['EMPLOYEE', 'MILITARY', 'PREMIUM_USER']];

@Component({
  selector: 'app-calculator',
  imports: [FormsModule, DatePipe, DecimalPipe],
  template: `
    <h1>FD calculator</h1>
    <p class="sub">See what a fixed deposit earns before you open one. Categories add a bonus rate, up to the bank's cap.</p>

    @for (e of setupErrors(); track e) { <div class="alert error">{{ e }}</div> }

    @if (loadingSetup()) {
      <div class="card muted">Loading rates…</div>
    } @else {
      <div class="grid two calc">
        <div class="card">
          <h2>Your deposit</h2>

          <div class="field">
            <label for="principal">Amount ({{ currency() }})</label>
            <input id="principal" type="number" [min]="limits().min ?? 0" [step]="step()" [(ngModel)]="model.principal" placeholder="e.g. 75000" [class.invalid]="errors()['principal']">
            @if (errors()['principal']; as m) { <div class="err-text">{{ m }}</div> }
            <div class="hint">{{ amountHint() }}</div>
          </div>

          <div class="grid two">
            <div class="field">
              <label for="termValue">Term</label>
              <input id="termValue" type="number" [(ngModel)]="model.termValue" [class.invalid]="errors()['termValue']">
              @if (errors()['termValue']; as m) { <div class="err-text">{{ m }}</div> }
              <div class="hint">{{ termHint() }}</div>
            </div>
            <div class="field">
              <label for="termUnit">Unit</label>
              <select id="termUnit" [(ngModel)]="model.termUnit">
                <option value="DAYS">Days</option>
                <option value="MONTHS">Months</option>
                <option value="YEARS">Years</option>
              </select>
            </div>
          </div>

          @if (rateSource() === 'PRODUCT') {
            <div class="field">
              <label for="product">FD product</label>
              <select id="product" [(ngModel)]="model.productCode" (ngModelChange)="onProductChange()">
                <option value="">Choose a product</option>
                @for (p of products(); track p.code) {
                  <option [value]="p.code">{{ p.name }} ({{ p.currency ?? 'INR' }})</option>
                }
              </select>
              <div class="hint">The rate comes from the product, so no base rate is entered.</div>
              @if (errors()['productCode']; as m) { <div class="err-text">{{ m }}</div> }
            </div>
          } @else {
            <div class="field">
              <label for="baseRate">Base rate (% per year)</label>
              <input id="baseRate" type="number" step="0.01" [(ngModel)]="model.baseRate" [class.invalid]="errors()['baseRate']">
              @if (errors()['baseRate']; as m) { <div class="err-text">{{ m }}</div> }
            </div>
          }

          <div class="grid two">
            <div class="field">
              <label for="interestType">Interest</label>
              <select id="interestType" [(ngModel)]="model.interestType">
                <option value="COMPOUND">Compound</option>
                <option value="SIMPLE">Simple</option>
              </select>
            </div>
            @if (model.interestType === 'COMPOUND') {
              <div class="field">
                <label for="compounding">Compounded</label>
                <select id="compounding" [(ngModel)]="model.compoundingFrequency">
                  <option value="MONTHLY">Monthly</option>
                  <option value="QUARTERLY">Quarterly</option>
                  <option value="HALF_YEARLY">Half-yearly</option>
                  <option value="ANNUALLY">Annually</option>
                </select>
              </div>
            }
          </div>

          @if (categorySource() === 'PROFILE') {
            <div class="field">
              <label>Your categories</label>
              <p class="muted" style="margin:4px 0">{{ myCategories().length ? myCategories().join(', ') : 'None on your profile' }}</p>
              <div class="hint">Taken from your customer profile.</div>
            </div>
          } @else {
            <div class="field">
              <label>Categories</label>
              <div class="chips">
                @for (c of categories(); track c.code) {
                  <button type="button" class="pick" [class.on]="isSelected(c.code)" (click)="toggleCategory(c.code)">
                    <span>{{ c.name }}</span>
                    <small>{{ isReplaced(c.code) ? 'replaced by Super Senior' : addOnLabel(c.additionalRatePercent) }}</small>
                  </button>
                }
              </div>
              @if (categories().length === 0) { <div class="hint">No categories are set up.</div> }
              <div class="hint">Choose what applies to the customer: one age band (Senior or Super Senior), one of Employee, Military or Premium User, and Women if it applies.</div>
              @if (isReplaced('SENIOR')) {
                <div class="hint">Super Senior Citizen replaces Senior Citizen: only the Super Senior extra is added, not both.</div>
              }
            </div>
          }

          @if (previewRate() !== null) {
            <p class="muted">Effective rate before calculation: <b>{{ previewRate() | number:'1.2-2' }}%</b></p>
          }

          @if (apiError()) { <div class="alert error">{{ apiError() }}</div> }

          <div class="row">
            <button class="btn" [disabled]="calculating()" (click)="calculate()">{{ calculating() ? 'Calculating…' : 'Calculate' }}</button>
            <button class="btn ghost" (click)="reset()">Reset</button>
          </div>
        </div>

        <div class="card">
          @if (result(); as r) {
            <h2>Your result</h2>
            <p class="big">{{ money(r.maturityAmount, r.currencyCode) }}</p>
            <p class="muted" style="margin-top:0">Maturity amount after {{ termText(r) }}</p>
            <dl class="facts">
              <div><dt>Interest earned</dt><dd>{{ money(r.interestEarned, r.currencyCode) }}</dd></div>
              <div><dt>Effective rate</dt><dd>{{ pct(r.effectiveRate) }}</dd></div>
              <div><dt>Base rate</dt><dd>{{ pct(r.baseRate) }}</dd></div>
              <div><dt>Category add-on</dt><dd>{{ pct(r.appliedAddOn) }}@if (r.categories.length) { <span class="muted"> ({{ r.categories.join(' + ') }})</span> }</dd></div>
              <div><dt>Starts</dt><dd>{{ r.startDate | date:'d MMM y' }}</dd></div>
              <div><dt>Matures</dt><dd>{{ r.maturityDate | date:'d MMM y' }}</dd></div>
            </dl>

            @if (r.maxRateCapApplied) {
              <div class="alert info" style="margin-top:14px">The product's maximum rate limit was applied.</div>
            }

            @if (isCustomer()) {
              <div class="row" style="margin-top:18px">
                <button class="btn small" [disabled]="reportBusy()" (click)="addToReport()">Add to report</button>
                <button class="btn small ghost" (click)="downloadReport()">Download report (CSV)</button>
              </div>
              @if (reportMessage(); as m) { <div class="alert ok" style="margin-top:12px">{{ m }}</div> }
              @if (reportError(); as m) { <div class="alert error" style="margin-top:12px">{{ m }}</div> }
            }
          } @else {
            <h2>Your result</h2>
            <p class="muted">Enter the amount and term, then press Calculate to see the maturity amount and the rate you get.</p>
          }
        </div>
      </div>
    }
  `,
  styles: [`
    .calc { align-items: start; }
    .chips { display: flex; flex-wrap: wrap; gap: 8px; }
    .pick { display: flex; flex-direction: column; align-items: flex-start; gap: 2px; padding: 8px 12px; border: 1px solid var(--line); border-radius: 8px; background: var(--field); cursor: pointer; font: inherit; color: var(--text); }
    .pick small { color: var(--muted); }
    .pick:hover { border-color: var(--accent-2); }
    .pick.on { border-color: var(--accent-2); background: var(--accent-soft); box-shadow: inset 0 0 0 1px var(--accent-2); }
    .pick.on small { color: var(--link); }
  `],
})
export class CalculatorPage implements OnInit {
  private readonly api = inject(CalcApi);
  private readonly auth = inject(AuthService);
  /** ?product=CODE (from the FD rates page) preselects that product once the list has loaded. */
  private readonly requestedProduct = inject(ActivatedRoute).snapshot.queryParamMap.get('product');
  /** Presentation only: the calculator backend allows reports for CUSTOMER tokens alone. */
  protected readonly isCustomer = computed(() => this.auth.isLoggedIn() && this.auth.role() === 'CUSTOMER');

  protected model: FormModel = defaultModel();

  protected readonly categories = signal<CategoryInfo[]>([]);
  protected readonly products = signal<CalcProductInfo[]>([]);
  protected readonly myCategories = signal<string[]>([]);
  protected readonly rateSource = signal('LOCAL');
  protected readonly categorySource = signal('REQUEST');

  protected readonly selected = signal<string[]>([]);
  protected readonly loadingSetup = signal(true);
  protected readonly setupErrors = signal<string[]>([]);
  protected readonly calculating = signal(false);
  protected readonly errors = signal<Record<string, string>>({});
  protected readonly apiError = signal('');
  protected readonly result = signal<FdCalculationResponse | null>(null);
  protected readonly reportBusy = signal(false);
  protected readonly reportMessage = signal<string | null>(null);
  protected readonly reportError = signal<string | null>(null);

  /** The categories that will count: the ticked ones, or the customer's own when the profile decides. */
  private readonly activeCategories = computed(() => this.categorySource() === 'PROFILE' ? this.myCategories() : this.selected());
  /** Extras stack with no limit, but Super Senior replaces Senior (the same rule the server applies). */
  private readonly appliedAddOn = computed(() => {
    const active = this.activeCategories();
    const superSenior = active.includes('SUPER_SENIOR') && this.addOnOf('SUPER_SENIOR') !== null;
    return active.filter(code => !(code === 'SENIOR' && superSenior))
      .reduce((sum, code) => sum + (this.addOnOf(code) ?? 0), 0);
  });

  ngOnInit(): void { this.loadSetup(); }

  private loadSetup(): void {
    this.loadingSetup.set(true);
    this.setupErrors.set([]);
    this.api.categories(null).subscribe({
      next: res => {
        this.categories.set(res.categories);
        this.rateSource.set(res.rateSource);
        this.categorySource.set(res.categorySource);
        if (res.rateSource === 'PRODUCT') {
          this.api.products().subscribe({
            next: list => {
              this.products.set(list);
              if (this.requestedProduct && list.some(p => p.code === this.requestedProduct)) {
                this.model.productCode = this.requestedProduct;
                this.onProductChange();
              }
            },
            error: e => this.setupErrors.set([errorMessage(e)])
          });
        }
        if (res.categorySource === 'PROFILE') { this.api.myCategories().subscribe({ next: list => this.myCategories.set(list), error: e => this.setupErrors.set([errorMessage(e)]) }); }
        this.loadingSetup.set(false);
      },
      error: e => { this.setupErrors.set([this.describe(e)]); this.loadingSetup.set(false); },
    });
  }

  protected onProductChange(): void {
    this.result.set(null);
    this.api.categories(this.model.productCode || null).subscribe({
      next: res => this.categories.set(res.categories),
      error: e => this.setupErrors.set([this.describe(e)]),
    });
  }

  protected addOnOf(code: string): number | null {
    const info = this.categories().find(c => c.code === code);
    return info && info.additionalRatePercent !== null ? Number(info.additionalRatePercent) : null;
  }

  protected isSelected(code: string): boolean { return this.selected().includes(code); }

  /** Senior Citizen is replaced (its extra is not added) when Super Senior is also chosen and the product prices it. */
  protected isReplaced(code: string): boolean {
    // only a signed-in customer's profile can hold both (they are 80 or over); ticked ones are exclusive
    return code === 'SENIOR' && this.activeCategories().includes('SENIOR') && this.activeCategories().includes('SUPER_SENIOR')
      && this.addOnOf('SUPER_SENIOR') !== null;
  }

  /**
   * Choosing a category un-chooses the ones that can't go with it, so only real-life combinations are possible:
   * Senior and Super Senior are age bands (one of them); Employee, Military and Premium User are the one category
   * the bank holds for a customer (one of them); General means none; Women goes with anything.
   */
  protected toggleCategory(code: string): void {
    this.selected.update(list => {
      if (list.includes(code)) { return list.filter(c => c !== code); }
      const exclusive = EXCLUSIVE.find(group => group.includes(code)) ?? [];
      const keep = code === 'GENERAL' ? [] : list.filter(c => c !== 'GENERAL' && !exclusive.includes(c));
      return [...keep, code];
    });
  }

  protected addOnLabel(value: number | null): string {
    return value === null ? 'depends on product' : '+' + Number(value).toFixed(2) + '%';
  }

  protected previewRate(): number | null {
    if (this.rateSource() !== 'LOCAL' || this.model.baseRate === null) { return null; }
    return Number(this.model.baseRate) + this.appliedAddOn();
  }

  protected termHint(): string {
    const limits = TERM_LIMITS[this.model.termUnit];
    return `Allowed: ${limits.min} to ${limits.max} ${this.model.termUnit.toLowerCase()}.`;
  }

  /** Same rules as the backend. Each message is keyed by the field it belongs to. */
  private validate(): Record<string, string> {
    const e: Record<string, string> = {};
    const m = this.model;
    const amount = principalError(m.principal, this.currency(), this.limits());
    if (amount) { e['principal'] = amount; }

    const limits = TERM_LIMITS[m.termUnit];
    if (m.termValue === null) { e['termValue'] = 'Enter the term'; }
    else if (!Number.isInteger(m.termValue) || m.termValue < limits.min || m.termValue > limits.max) {
      e['termValue'] = `For ${m.termUnit.toLowerCase()}, enter a whole number from ${limits.min} to ${limits.max}`;
    }

    if (this.rateSource() === 'LOCAL') {
      if (m.baseRate === null || m.baseRate <= 0) { e['baseRate'] = 'Enter a base rate above 0'; }
      else if (m.baseRate > 15) { e['baseRate'] = 'The base rate cannot be more than 15% a year'; }
    } else if (!m.productCode) {
      e['productCode'] = 'Choose an FD product';
    }
    return e;
  }
  private buildRequest(): FdCalculationRequest {
    const m = this.model;
    return {
      principal: Number(m.principal),
      term: { value: Number(m.termValue), unit: m.termUnit },
      baseRate: this.rateSource() === 'LOCAL' ? Number(m.baseRate) : null,
      categories: this.categorySource() === 'PROFILE' ? [] : this.selected(),
      interestType: m.interestType,
      compoundingFrequency: m.interestType === 'COMPOUND' ? m.compoundingFrequency : null,
      productCode: this.rateSource() === 'PRODUCT' ? m.productCode : null,
    };
  }

  protected calculate(): void {
    this.reportMessage.set(null);
    this.reportError.set(null);
    this.apiError.set('');
    const problems = this.validate();
    this.errors.set(problems);
    if (Object.keys(problems).length > 0) { this.result.set(null); return; }
    this.calculating.set(true);
    this.api.calculate(this.buildRequest()).subscribe({
      next: res => { this.result.set(res); this.calculating.set(false); },
      error: e => { this.result.set(null); this.apiError.set(this.describe(e)); this.calculating.set(false); },
    });
  }

  protected addToReport(): void {
    this.reportMessage.set(null);
    this.reportError.set(null);
    this.reportBusy.set(true);
    this.api.addToReport(this.buildRequest()).subscribe({
      next: res => {
        this.reportMessage.set(`Row ${res.report.rowsInFile} added to ${res.report.fileName}.`);
        this.reportBusy.set(false);
      },
      error: e => { this.reportError.set(this.describe(e)); this.reportBusy.set(false); },
    });
  }

  protected downloadReport(): void {
    this.reportError.set(null);
    this.api.downloadReport().subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = url;
        link.download = 'fd_report.csv';
        link.click();
        URL.revokeObjectURL(url);
      },
      error: e => {
        if (e instanceof HttpErrorResponse && e.status === 404) {
          this.reportError.set("No report yet. Calculate first, then click 'Add to report'.");
        } else {
          this.reportError.set(this.describe(e));
        }
      },
    });
  }

  protected reset(): void {
    this.model = defaultModel();
    this.selected.set([]);
    this.errors.set({});
    this.apiError.set('');
    this.result.set(null);
    this.reportMessage.set(null);
    this.reportError.set(null);
  }

  /** A result amount in the deposit's own currency (the server rounds it to that currency's decimals). */
  protected money(value: number | null | undefined, currency: string | null | undefined): string {
    return formatMoney(value, currency || 'INR');
  }

  /** The chosen product, when rates come from products. */
  private product(): CalcProductInfo | undefined {
    return this.rateSource() === 'PRODUCT' ? this.products().find(p => p.code === this.model.productCode) : undefined;
  }

  /** Amounts are in the product's currency; without a product (or with built-in rates) the calculator works in rupees. */
  protected currency(): string {
    return (this.product()?.currency || 'INR').toUpperCase();
  }

  /** A product's own limits replace the calculator's rupee ones. */
  protected limits(): AmountLimits {
    const p = this.product();
    return p ? { min: p.minAmount, max: p.maxAmount } : RUPEE_LIMITS;
  }

  protected step(): string { return amountStep(this.currency()); }

  protected amountHint(): string {
    const { min, max } = this.limits(), ccy = this.currency();
    if (this.rateSource() === 'PRODUCT' && !this.product()) { return 'Choose a product to see its deposit limits.'; }
    if (min == null && max == null) { return `Any amount in ${ccy}.`; }
    return [min != null ? `Minimum ${formatMoney(min, ccy)}` : '', max != null ? `maximum ${formatMoney(max, ccy)}` : '']
      .filter(Boolean).join(' · ') + '.';
  }

  protected pct(value: number | null | undefined): string {
    return value === null || value === undefined ? '-' : Number(value).toFixed(2) + '%';
  }

  protected termText(r: FdCalculationResponse): string {
    return `${r.termValue} ${r.termUnit.toLowerCase()}`;
  }

  /** The calculator reports errors as { message, details }; show the details when there are any. */
  private describe(err: unknown): string {
    if (err instanceof HttpErrorResponse && err.error && Array.isArray(err.error.details) && err.error.details.length) {
      return (err.error.details as string[]).join(' ');
    }
    return errorMessage(err);
  }
}
