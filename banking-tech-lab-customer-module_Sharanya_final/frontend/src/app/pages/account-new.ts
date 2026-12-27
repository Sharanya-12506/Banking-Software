import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { FdApi } from '../core/fd-api.service';
import { CreateFdAccountRequest, FdOpenRequest, RateQuote } from '../core/fd.models';
import { Product, SavingsAccount } from '../core/models';
import { errorMessage } from '../core/errors';
import { MoneyPipe } from '../core/money';

/**
 * Opening a fixed deposit. Staff open one for any customer and it is booked at once. A customer opens one for
 * themselves: it is sent as a request, checked like a booking, and booked only when a bank officer or admin
 * approves it (savings funding is debited then). Nobody picks a rate: the server works it out from the product and
 * the customer's profile categories (stacked extras, capped at the product's max rate), and the page shows it.
 */

const CATEGORY_NAMES: Record<string, string> = {
  WOMEN: 'Women', SENIOR_CITIZEN: 'Senior citizen', SUPER_SENIOR: 'Super senior citizen', EMPLOYEE: 'Employee',
  MILITARY: 'Military', PREMIUM_USER: 'Premium user'
};
const categoryName = (code: string) => CATEGORY_NAMES[code] ?? code.charAt(0) + code.slice(1).toLowerCase().replace(/_/g, ' ');
const pct = (v: number) => `${Number(v).toFixed(2)}%`;
@Component({
  selector: 'app-account-new',
  imports: [FormsModule, RouterLink, MoneyPipe],
  template: `
    <p><a routerLink="/fd" class="muted">← Back to fixed deposits</a></p>
    <h1>{{ isStaff() ? 'New FD account' : 'Open a fixed deposit' }}</h1>
    <p class="sub">{{ isStaff()
      ? 'Open a fixed deposit for a customer. It is booked straight away, on the bank\\'s business date.'
      : 'Choose a product and rate. Your request goes to a bank officer; the deposit opens on the day it is approved.' }}</p>

    @if (error()) { <div class="alert error">{{ error() }}</div> }

    @if (sent(); as r) {
      <div class="alert ok">Request #{{ r.requestId }} sent: {{ r.principal | money:(r.currencyCode ?? 'INR') }} in {{ r.productCode }}
        for {{ r.tenureMonths }} months. A bank officer will review it; you can follow it under Fixed deposits.</div>
      <p><a class="btn" routerLink="/fd">Go to my fixed deposits</a></p>
    } @else {
      <div class="card narrow-form">
        <div class="grid two">
          @if (isStaff()) {
            <div class="field">
              <label for="custId">Customer ID</label>
              <input id="custId" [(ngModel)]="form.custId" (blur)="loadSavings(); refreshQuote()" placeholder="CUST00000001" [class.invalid]="errors()['custId']">
              @if (errors()['custId']; as m) { <div class="err-text">{{ m }}</div> }
            </div>
          }
          <div class="field">
            <label for="productCode">Product</label>
            <select id="productCode" [(ngModel)]="form.productCode" (ngModelChange)="pickProduct($event)" [class.invalid]="errors()['productCode']">
              <option value="">Choose a product…</option>
              @for (p of products(); track p.PRODUCT_CODE) {
                <option [value]="p.PRODUCT_CODE">{{ p.PRODUCT_NAME }} ({{ p.PRODUCT_CODE }}, {{ p.CURRENCY }})</option>
              }
            </select>
            @if (errors()['productCode']; as m) { <div class="err-text">{{ m }}</div> }
            @if (product(); as p) {
              <div class="hint">{{ p.MIN_AMOUNT != null ? 'From ' + (p.MIN_AMOUNT | money:p.CURRENCY) : '' }}{{ p.MAX_AMOUNT != null ? ' up to ' + (p.MAX_AMOUNT | money:p.CURRENCY) : '' }}</div>
            }
          </div>
          <div class="field">
            <label for="principal">Deposit amount</label>
            <input id="principal" type="number" min="1" step="0.01" [(ngModel)]="form.principal" (change)="refreshQuote()" [class.invalid]="errors()['principal']">
            @if (errors()['principal']; as m) { <div class="err-text">{{ m }}</div> }
          </div>
          <div class="field">
            <label for="tenure">Tenure (months)</label>
            <input id="tenure" type="number" min="1" [(ngModel)]="form.tenureMonths" (change)="refreshQuote()" [class.invalid]="errors()['tenureMonths']">
            @if (errors()['tenureMonths']; as m) { <div class="err-text">{{ m }}</div> }
          </div>
          <div class="field">
            <label>Interest rate</label>
            @if (quote(); as q) {
              <div class="rate-quote"><strong>{{ quoteText(q) }}</strong></div>
              @if (q.maxRateApplied) { <div class="hint">Capped at the product's maximum rate of {{ q.maxRate }}% (the extras add up to {{ q.uncappedRate }}%).</div> }
            } @else if (quoteError()) {
              <div class="err-text">{{ quoteError() }}</div>
            } @else {
              <div class="hint">{{ isStaff() ? 'Shown once the customer ID, product, amount and tenure are filled in.' : 'Shown once you choose a product, amount and tenure.' }}</div>
            }
          </div>
          <div class="field">
            <label for="maturity">At maturity</label>
            <select id="maturity" [(ngModel)]="form.maturityInstruction">
              <option value="PAYOUT">Pay out to my savings account</option>
              <option value="RENEW">Renew the deposit</option>
            </select>
          </div>
          <div class="field">
            <label for="interest">Interest type</label>
            <select id="interest" [(ngModel)]="form.interestType">
              <option value="COMPOUND">Compound</option>
              <option value="SIMPLE">Simple</option>
            </select>
          </div>
          <div class="field">
            <label for="funding">Pay for it from</label>
            <select id="funding" [(ngModel)]="form.fundingAccountNum" [class.invalid]="errors()['fundingAccountNum']">
              <option value="">{{ isStaff() ? 'Paid in separately (cash / cheque)' : 'I will pay at the branch (cash / cheque)' }}</option>
              @for (s of fundingAccounts(); track s.acctNum) {
                <option [value]="s.acctNum">Savings {{ s.acctNum }}: {{ s.balance | money:s.currencyCode:s.currencyDecimals }}</option>
              }
            </select>
            @if (errors()['fundingAccountNum']; as m) { <div class="err-text">{{ m }}</div> }
            @if (!isStaff() && form.fundingAccountNum) { <div class="hint">The amount is taken from this account when the bank approves your request.</div> }
          </div>
          <div class="field">
            <label for="payout">Payouts go to</label>
            <select id="payout" [(ngModel)]="form.payoutAccountNum">
              <option value="">First savings account in this currency</option>
              @for (s of fundingAccounts(); track s.acctNum) { <option [value]="s.acctNum">Savings {{ s.acctNum }}</option> }
            </select>
          </div>
        </div>

        <div class="row end" style="margin-top:16px">
          <button class="btn" [disabled]="busy()" (click)="submit()">
            {{ busy() ? (isStaff() ? 'Opening…' : 'Sending…') : (isStaff() ? 'Open account' : 'Send for approval') }}</button>
        </div>
      </div>
    }
  `,
  styles: [`.narrow-form { max-width: 760px; }`],
})
export class AccountNewPage {
  private readonly fd = inject(FdApi);
  private readonly api = inject(ApiService);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly isStaff = computed(() => this.auth.role() !== 'CUSTOMER');
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly sent = signal<FdOpenRequest | null>(null);
  protected readonly products = signal<Product[]>([]);
  protected readonly product = signal<Product | null>(null);
  /** The worked-out rate for the current product, amount, tenure and customer (the customer never picks one). */
  protected readonly quote = signal<RateQuote | null>(null);
  protected readonly quoteError = signal('');
  private readonly savings = signal<SavingsAccount[]>([]);
  /** ACTIVE savings accounts in the chosen product's currency: the only ones that can fund it or take its payouts. */
  protected readonly fundingAccounts = computed(() => {
    const ccy = this.product()?.CURRENCY;
    return this.savings().filter(s => s.status === 'ACTIVE' && (!ccy || s.currencyCode === ccy));
  });

  protected form = {
    custId: '',
    productCode: '',
    principal: null as number | null,
    tenureMonths: 12 as number | null,
    maturityInstruction: 'PAYOUT',
    interestType: 'COMPOUND',
    fundingAccountNum: '',
    payoutAccountNum: '',
  };

  /** Messages under each field, set when the form is submitted. */
  protected readonly errors = signal<Record<string, string>>({});

  constructor() {
    // product-service only returns ACTIVE products to customers; staff also get drafts, which can't be booked
    this.api.products().subscribe({
      next: page => this.products.set(page.items.filter(p => p.PRODUCT_TYPE === 'FD' && p.STATUS === 'ACTIVE')),
      error: e => this.error.set(errorMessage(e)),
    });
    if (!this.isStaff()) {
      this.api.me().subscribe({
        next: me => {
          this.form.custId = me.custId ?? '';
          if (!me.custId) { this.error.set('Complete your customer profile before opening a fixed deposit.'); }
        },
        error: e => this.error.set(errorMessage(e)),
      });
      this.loadSavings();
    }
  }

  protected pickProduct(code: string): void {
    this.product.set(this.products().find(p => p.PRODUCT_CODE === code) ?? null);
    this.form.fundingAccountNum = '';
    this.form.payoutAccountNum = '';
    this.refreshQuote();
  }

  /** A customer's own accounts; for staff, the accounts of the customer ID typed in. */
  protected loadSavings(): void {
    const custId = this.isStaff() ? this.form.custId.trim() : undefined;
    if (this.isStaff() && !custId) { this.savings.set([]); return; }
    this.api.savings(custId).subscribe({ next: s => this.savings.set(s.accounts), error: () => this.savings.set([]) });
  }

  /** Asks the FD service for the rate once everything it depends on is filled in. */
  protected refreshQuote(): void {
    const f = this.form;
    this.quote.set(null);
    this.quoteError.set('');
    const custId = this.isStaff() ? f.custId.trim() : undefined;
    if (!f.productCode || !f.principal || Number(f.principal) <= 0 || !f.tenureMonths || Number(f.tenureMonths) < 1
        || (this.isStaff() && !custId)) { return; }
    this.fd.rateQuote(f.productCode, Number(f.principal), Number(f.tenureMonths), custId).subscribe({
      next: q => this.quote.set(q),
      error: e => this.quoteError.set(errorMessage(e)),
    });
  }

  /** e.g. "General 6.40% + Women 0.10% + Senior citizen 0.50% = 7.00%" */
  protected quoteText(q: RateQuote): string {
    const parts = [`General ${pct(q.baseRate)}`, ...Object.entries(q.extras).map(([c, v]) => `${categoryName(c)} ${pct(v)}`)];
    return parts.length === 1 ? pct(q.effectiveRate) + ' (general rate)' : `${parts.join(' + ')} = ${pct(q.effectiveRate)}`;
  }

  protected submit(): void {
    const f = this.form;
    const problems: Record<string, string> = {};
    if (!f.custId.trim()) problems['custId'] = 'Enter the customer ID';
    if (!f.productCode) problems['productCode'] = 'Choose a product';
    if (!f.principal || Number(f.principal) <= 0) problems['principal'] = 'Enter an amount greater than zero';
    if (!f.tenureMonths || !Number.isInteger(Number(f.tenureMonths)) || Number(f.tenureMonths) < 1) problems['tenureMonths'] = 'Enter a whole number of months, 1 or more';
    const funding = this.fundingAccounts().find(s => s.acctNum === f.fundingAccountNum);
    if (funding && f.principal && funding.balance < Number(f.principal)) problems['fundingAccountNum'] = 'This account does not hold enough for the deposit';
    this.errors.set(problems);
    if (Object.keys(problems).length > 0) {
      this.error.set(!this.isStaff() && problems['custId'] ? 'Complete your customer profile before opening a fixed deposit.' : '');
      return;
    }
    const body: CreateFdAccountRequest = {
      custId: f.custId.trim(),
      productCode: f.productCode,
      principal: Number(f.principal),
      tenureMonths: Number(f.tenureMonths),
      currencyCode: this.product()?.CURRENCY,
      interestType: f.interestType,
      maturityInstruction: f.maturityInstruction,
      initialRoles: [{ custId: f.custId.trim(), roleType: 'OWNER', isPrimary: true }],
      fundingSource: f.fundingAccountNum ? 'SAVINGS' : 'EXTERNAL',
      fundingAccountNum: f.fundingAccountNum || undefined,
      payoutAccountNum: f.payoutAccountNum || undefined,
    };
    this.busy.set(true);
    this.error.set('');
    if (this.isStaff()) {
      this.fd.createAccount(body).subscribe({
        next: a => void this.router.navigate(['/fd', a.fdaId]),
        error: e => { this.error.set(errorMessage(e)); this.busy.set(false); },
      });
    } else {
      this.fd.requestOpening(body).subscribe({
        next: r => { this.sent.set(r); this.busy.set(false); },
        error: e => { this.error.set(errorMessage(e)); this.busy.set(false); },
      });
    }
  }
}
