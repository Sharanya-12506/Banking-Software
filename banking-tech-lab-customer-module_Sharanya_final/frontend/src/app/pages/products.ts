import { inLanguage } from '../core/i18n';
import { Component, computed, inject, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, ValidatorFn, Validators } from '@angular/forms';
import { catchError, forkJoin, of } from 'rxjs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { CompoundingFrequency, Product, ProductFee, ProductRate } from '../core/models';
import { errorMessage, today } from '../core/errors';
import { FieldErrorComponent } from '../core/field-error';
import { MoneyPipe, formatMoney, minorUnits } from '../core/money';

/** fees are only loaded for staff (the fee list is staff-only); everyone else gets an empty list. */
interface ProductCard { product: Product; rates: ProductRate[]; fees: ProductFee[]; }

/**
 * Customer categories a rate row can target. These are product-service's own codes (table CUST_CL), not the
 * customer module's: the portal's /api/customer-category route goes to the customer service, so they are listed here.
 */
const RATE_CATEGORIES: { code: string; name: string }[] = [
  { code: 'GENERAL', name: 'General' },
  { code: 'SENIOR_CITIZEN', name: 'Senior citizen' },
  { code: 'SUPER_SENIOR', name: 'Super senior citizen' },
  { code: 'WOMEN', name: 'Women' },
  { code: 'EMPLOYEE', name: 'Bank employee' },
  { code: 'MILITARY', name: 'Military' },
  { code: 'PREMIUM_USER', name: 'Premium user' }
];

const COMPOUNDING: { value: CompoundingFrequency; name: string }[] = [
  { value: 'MONTHLY', name: 'Monthly' },
  { value: 'QUARTERLY', name: 'Quarterly' },
  { value: 'HALF_YEARLY', name: 'Half-yearly' },
  { value: 'ANNUALLY', name: 'Annually' }
];

/** Charges the bank already uses (V12 / V14); the fee type field also takes any other code. */
const FEE_TYPES = ['PREMATURE_PENALTY', 'WITHDRAWAL_CHARGE', 'TDS', 'CLOSURE_CHARGE', 'PROCESSING'];
const FEE_TRIGGERS = ['PREMATURE_WITHDRAWAL', 'INTEREST_CREDIT', 'EARLY_CLOSURE', 'ACCOUNT_OPENING'];

/** Empty number inputs come back as null or ''; product-service wants null. */
const num = (n: number | null) => n === null || (n as unknown) === '' ? null : Number(n);

/** Group check: the `max` control must not be below the `min` one (the same rule product-service applies). */
function ordered(min: string, max: string, error: string): ValidatorFn {
  return (group: AbstractControl): ValidationErrors | null => {
    const lo = num(group.get(min)?.value), hi = num(group.get(max)?.value);
    return lo !== null && hi !== null && hi < lo ? { [error]: true } : null;
  };
}

/**
 * A fee is a flat amount or a percentage, never both: the "Charged as" choice decides which value is required
 * (the other is ignored and never sent).
 */
export const feeValueRequired: ValidatorFn = (group: AbstractControl): ValidationErrors | null => {
  const basis = group.get('basis')?.value;
  const value = num(group.get(basis === 'PERCENT' ? 'percent' : 'amount')?.value);
  return value === null ? { feeValue: true } : null;
};

/**
 * product-service stores a fee amount with 2 decimals (PRDFE_FEE_AMOUNT) and would round a third one away, so a fee
 * may have no more decimals than its currency has, and at most 2: a KWD fee of 5.125 is refused rather than saved as 5.13.
 */
export function feeDecimals(currency: string): number {
  return Math.min(minorUnits(currency), 2);
}

export function maxDecimals(decimals: number): ValidatorFn {
  return (control: AbstractControl): ValidationErrors | null => {
    const v = control.value;
    if (v === null || v === '') { return null; }
    return (String(v).split('.')[1] ?? '').length > decimals ? { decimals: { max: decimals } } : null;
  };
}

/**
 * Every ACTIVE product the bank offers, with its rate matrix, read live from the Product & Pricing module.
 * Admins and bank officers also manage products here: add SAVINGS / FD drafts, remove drafts, activate a draft
 * once it has rate rows, and withdraw active products. The role check only decides what is shown; product-service
 * enforces the same rules.
 */
@Component({
  selector: 'app-products',
  imports: [DecimalPipe, MoneyPipe, ReactiveFormsModule, FieldErrorComponent],
  template: `
    <h1>Bank products</h1>
    <p class="sub">Products currently offered by the bank, with base rates and the extra rate each customer category earns.
      On savings accounts the extras add up: a woman who is a senior citizen gets both.</p>
    @if (error()) { <div class="alert error">{{ error() }}</div> }
    @if (message()) { <div class="alert ok">{{ message() }}</div> }
    @if (loading()) { <p class="muted">Loading products…</p> }

    @if (isStaff()) {
      <div class="card">
        <h2>Add a product</h2>
        <p class="sub">New products start as <b>drafts</b>. Customers cannot see a draft. Configure at least one rate row
          for it, then activate it.</p>
        <form [formGroup]="form" (ngSubmit)="addProduct()">
          <div class="grid">
            <div class="field"><label>Product type *</label>
              <select formControlName="type"><option value="SAVINGS">Savings account</option><option value="FD">Fixed deposit</option></select></div>
            <div class="field"><label>Product code *</label><input formControlName="code" maxlength="20" placeholder="e.g. FD_GOLD"
                [class.invalid]="form.controls.code.touched && form.controls.code.dirty && form.controls.code.invalid">
              <app-field-error [control]="form.controls.code" [messages]="{ required: 'Enter a product code' }" /></div>
            <div class="field"><label>Product ID *</label><input formControlName="id" maxlength="20" placeholder="e.g. FDG100"
                [class.invalid]="form.controls.id.touched && form.controls.id.dirty && form.controls.id.invalid">
              <app-field-error [control]="form.controls.id" [messages]="{ required: 'Enter a product ID' }" /></div>
            <div class="field"><label>Name *</label><input formControlName="name" maxlength="100"
                [class.invalid]="form.controls.name.touched && form.controls.name.dirty && form.controls.name.invalid">
              <app-field-error [control]="form.controls.name" [messages]="{ required: 'Enter the product name' }" /></div>
            <div class="field"><label>Currency *</label><input formControlName="currency" maxlength="3"
                [class.invalid]="form.controls.currency.touched && form.controls.currency.dirty && form.controls.currency.invalid">
              <app-field-error [control]="form.controls.currency" [messages]="{ required: 'Enter a currency code', pattern: 'Use a 3-letter code such as INR' }" /></div>
            <div class="field"><label>Interest compounding *</label>
              <select formControlName="compounding">
                @for (f of compoundingOptions; track f.value) { <option [value]="f.value">{{ f.name }}</option> }
              </select>
              <div class="hint">How often interest is added to the balance{{ form.controls.type.value === 'SAVINGS' ? ' (credited)' : '' }}.</div></div>
            <div class="field"><label>Effective date *</label><input type="date" formControlName="effectiveDate"></div>
            <div class="field"><label>{{ form.controls.type.value === 'SAVINGS' ? 'Minimum balance' : 'Minimum amount' }} *</label>
              <input type="number" min="0" step="0.01" formControlName="minAmount" [class.invalid]="form.controls.minAmount.touched && form.controls.minAmount.dirty && form.controls.minAmount.invalid">
              <app-field-error [control]="form.controls.minAmount" [messages]="{ required: 'Enter the minimum amount', min: 'Cannot be negative' }" /></div>
            <div class="field"><label>Maximum amount *</label>
              <input type="number" min="0" step="0.01" formControlName="maxAmount" [class.invalid]="form.controls.maxAmount.touched && form.controls.maxAmount.dirty && (form.controls.maxAmount.invalid || form.hasError('amountRange'))">
              <app-field-error [control]="form.controls.maxAmount" [messages]="{ required: 'Enter the maximum amount', min: 'Cannot be negative' }" />
              @if (form.controls.maxAmount.touched && form.controls.maxAmount.dirty && form.hasError('amountRange')) { <div class="err-text">Must be at least the minimum amount</div> }</div>
            <div class="field"><label>Minimum rate (%) *</label>
              <input type="number" min="0" step="0.01" formControlName="minRate" [class.invalid]="form.controls.minRate.touched && form.controls.minRate.dirty && form.controls.minRate.invalid">
              <app-field-error [control]="form.controls.minRate" [messages]="{ required: 'Enter the minimum rate', min: 'Cannot be negative' }" /></div>
            <div class="field"><label>Maximum rate (%) *</label>
              <input type="number" min="0" step="0.01" formControlName="maxRate" [class.invalid]="form.controls.maxRate.touched && form.controls.maxRate.dirty && (form.controls.maxRate.invalid || form.hasError('rateRange'))">
              <app-field-error [control]="form.controls.maxRate" [messages]="{ required: 'Enter the maximum rate', min: 'Cannot be negative' }" />
              @if (form.controls.maxRate.touched && form.controls.maxRate.dirty && form.hasError('rateRange')) { <div class="err-text">Must be at least the minimum rate</div> }</div>
          </div>
          <button class="btn" [disabled]="form.invalid || busy()">{{ busy() ? 'Saving…' : 'Add as draft' }}</button>
        </form>
      </div>

      <div class="card">
        <h2>Manage products</h2>
        <p class="sub">Drafts can be removed. An active product is <b>withdrawn</b>, not deleted, so its history is kept.</p>
        <table>
          <thead><tr><th>Product</th><th>Type</th><th>Status</th><th>Rate rows</th><th></th></tr></thead>
          <tbody>
            @for (c of allCards(); track c.product.PRODUCT_CODE) {
              <tr>
                <td>{{ c.product.PRODUCT_NAME }}<br><span class="muted mono">{{ c.product.PRODUCT_CODE }}</span></td>
                <td>{{ typeName(c.product.PRODUCT_TYPE) }}</td>
                <td><span class="chip">{{ c.product.STATUS }}</span>
                  @if (c.product.STATUS === 'DRAFT') {
                    <div class="hint">{{ c.rates.length ? (isAdmin() ? 'Ready to activate.' : 'Ready for an admin to activate.') : 'Add at least one rate row before it can be activated.' }}</div>
                  }</td>
                <td>{{ c.rates.length }}</td>
                <td>
                  <div class="row">
                    <button class="btn small ghost" (click)="toggleRates(c)">
                      {{ openRates() === c.product.PRODUCT_CODE ? 'Hide rates' : (canEditRates(c.product) ? 'Rate rows' : 'View rates') }}</button>
                    @if (c.product.STATUS === 'DRAFT' && isAdmin()) {
                      <button class="btn small" [disabled]="busy() || !c.rates.length" (click)="activate(c.product)"
                              [title]="c.rates.length ? 'Publish this product' : 'Needs at least one rate row'">Activate</button>
                    }
                    @if (c.product.STATUS === 'DRAFT' || c.product.STATUS === 'UNDER_ESTABLISHMENT') {
                      <button class="btn small danger" [disabled]="busy()" (click)="remove(c.product)">Remove</button>
                    }
                    @if (c.product.STATUS === 'ACTIVE' && isAdmin()) {
                      <button class="btn small ghost" [disabled]="busy()" (click)="withdraw(c.product)">Withdraw</button>
                    }
                  </div>
                </td>
              </tr>
              @if (openRates() === c.product.PRODUCT_CODE) {
                <tr><td colspan="5">
                  <h3 style="margin:4px 0 8px">Rate rows for {{ c.product.PRODUCT_CODE }}</h3>
                  @if (c.rates.length) {
                    <table>
                      <thead><tr><th>Rate ID</th><th>Category</th>
                        @if (c.product.PRODUCT_TYPE === 'FD') { <th>Tenure (months)</th> }
                        <th>Amount</th><th>Base</th><th>Extra</th><th>Effective</th><th>From</th><th></th></tr></thead>
                      <tbody>
                        @for (r of c.rates; track r.RATE_ID) {
                          <tr>
                            <td class="mono">{{ r.RATE_ID }}</td>
                            <td>{{ categoryName(r.CATEGORY_CODE) }}</td>
                            @if (c.product.PRODUCT_TYPE === 'FD') { <td>{{ tenure(r) }}</td> }
                            <td>{{ amountRange(r, c.product.CURRENCY) }}</td>
                            <td>{{ r.BASE_RATE | number:'1.2-2' }}%</td>
                            <td>{{ r.ADDITIONAL_RATE_PERCENT ? '+' + (r.ADDITIONAL_RATE_PERCENT | number:'1.2-2') + '%' : '-' }}</td>
                            <td><strong>{{ (r.EFFECTIVE_RATE ?? r.BASE_RATE + (r.ADDITIONAL_RATE_PERCENT ?? 0)) | number:'1.2-2' }}%</strong></td>
                            <td>{{ r.EFFECTIVE_DATE ?? '-' }}{{ r.EXPIRY_DATE ? ' to ' + r.EXPIRY_DATE : '' }}</td>
                            <td>
                              @if (isAdmin()) {
                                <button class="btn small danger" [disabled]="busy()" (click)="removeRate(r)">Remove</button>
                              }
                            </td>
                          </tr>
                        }
                      </tbody>
                    </table>
                  } @else {
                    <p class="muted">No rate rows yet.</p>
                  }

                  @if (canEditRates(c.product)) {
                    <form [formGroup]="rateForm" (ngSubmit)="addRate(c)" style="margin-top:12px">
                      @if (c.product.STATUS !== 'DRAFT') {
                        <div class="alert info">This product is {{ c.product.STATUS }}: a new rate row is offered to customers straight away.</div>
                      }
                      <p class="sub">Add a rate row. Leave category blank for a row that applies to every customer.
                        Rows of the same category must not overlap in tenure, amount and dates.
                        @if (c.product.MIN_RATE != null || c.product.MAX_RATE != null) {
                          This product allows a base rate of at least {{ c.product.MIN_RATE ?? 0 }}% and an effective rate of at most {{ c.product.MAX_RATE ?? '-' }}%.
                        }</p>
                      <div class="grid">
                        <div class="field"><label>Rate ID *</label><input formControlName="rateId" maxlength="20"
                            [class.invalid]="rateForm.controls.rateId.touched && rateForm.controls.rateId.dirty && rateForm.controls.rateId.invalid">
                          <app-field-error [control]="rateForm.controls.rateId" [messages]="{ required: 'Enter a rate ID' }" /></div>
                        <div class="field"><label>Customer category</label>
                          <select formControlName="category">
                            <option value="">All customers</option>
                            @for (cat of rateCategories; track cat.code) { <option [value]="cat.code">{{ cat.name }}</option> }
                          </select></div>
                        @if (c.product.PRODUCT_TYPE === 'FD') {
                          <div class="field"><label>Minimum tenure (months) *</label>
                            <input type="number" min="0" step="1" formControlName="minTenure" [class.invalid]="rateForm.controls.minTenure.touched && rateForm.controls.minTenure.dirty && rateForm.controls.minTenure.invalid">
                            <app-field-error [control]="rateForm.controls.minTenure" [messages]="{ required: 'Enter the minimum tenure', min: 'Cannot be negative', pattern: 'Use whole months' }" /></div>
                          <div class="field"><label>Maximum tenure (months) *</label>
                            <input type="number" min="1" step="1" formControlName="maxTenure" [class.invalid]="rateForm.controls.maxTenure.touched && rateForm.controls.maxTenure.dirty && (rateForm.controls.maxTenure.invalid || rateForm.hasError('tenureRange'))">
                            <app-field-error [control]="rateForm.controls.maxTenure" [messages]="{ required: 'Enter the maximum tenure', min: 'Must be at least 1 month', pattern: 'Use whole months' }" />
                            @if (rateForm.controls.maxTenure.touched && rateForm.controls.maxTenure.dirty && rateForm.hasError('tenureRange')) { <div class="err-text">Must be at least the minimum tenure</div> }</div>
                        }
                        <div class="field"><label>Minimum amount *</label>
                          <input type="number" min="0" step="0.01" formControlName="minAmount" [class.invalid]="rateForm.controls.minAmount.touched && rateForm.controls.minAmount.dirty && rateForm.controls.minAmount.invalid">
                          <app-field-error [control]="rateForm.controls.minAmount" [messages]="{ required: 'Enter the minimum amount', min: 'Cannot be negative' }" /></div>
                        <div class="field"><label>Maximum amount *</label>
                          <input type="number" min="0" step="0.01" formControlName="maxAmount" [class.invalid]="rateForm.controls.maxAmount.touched && rateForm.controls.maxAmount.dirty && (rateForm.controls.maxAmount.invalid || rateForm.hasError('amountRange'))">
                          <app-field-error [control]="rateForm.controls.maxAmount" [messages]="{ required: 'Enter the maximum amount', min: 'Cannot be negative' }" />
                          @if (rateForm.controls.maxAmount.touched && rateForm.controls.maxAmount.dirty && rateForm.hasError('amountRange')) { <div class="err-text">Must be at least the minimum amount</div> }</div>
                        <div class="field"><label>Base rate (%) *</label><input type="number" min="0" step="0.01" formControlName="baseRate"
                            [class.invalid]="rateForm.controls.baseRate.touched && rateForm.controls.baseRate.dirty && rateForm.controls.baseRate.invalid">
                          <app-field-error [control]="rateForm.controls.baseRate" [messages]="{ required: 'Enter the base rate', min: 'Cannot be negative' }" /></div>
                        <div class="field"><label>Extra for this category (%)</label><input type="number" min="0" step="0.01" formControlName="additional"></div>
                        <div class="field"><label>Effective from</label><input type="date" formControlName="effectiveDate"></div>
                        <div class="field"><label>Expires on</label><input type="date" formControlName="expiryDate"></div>
                      </div>
                      <button class="btn" [disabled]="rateForm.invalid || busy()">{{ busy() ? 'Saving…' : 'Add rate row' }}</button>
                    </form>
                  }

                  <h3 style="margin:20px 0 8px">Fees for {{ c.product.PRODUCT_CODE }}</h3>
                  @if (feeError()) { <div class="alert error" role="alert">{{ feeError() }}</div> }
                  @if (feeMessage()) { <div class="alert ok" role="status">{{ feeMessage() }}</div> }
                  @if (c.fees.length) {
                    <table>
                      <thead><tr><th>Type</th><th>Name</th><th>Amount or percent</th><th>Trigger</th><th>Category</th>
                        <th>Effective</th><th>Expires</th><th></th></tr></thead>
                      <tbody>
                        @for (f of c.fees; track f.FEE_RATE_ID) {
                          <tr>
                            <td class="mono">{{ f.FEE_TYPE }}</td>
                            <td>{{ f.FEE_NAME }}</td>
                            <td>{{ feeValue(f, c.product.CURRENCY) }}</td>
                            <td class="mono">{{ f.TRIGGER_EVENT ?? '-' }}</td>
                            <td>{{ categoryName(f.CATEGORY_CODE) }}</td>
                            <td>{{ f.EFFECTIVE_DATE ?? '-' }}</td>
                            <td>{{ f.EXPIRY_DATE ?? '-' }}</td>
                            <td>
                              @if (isAdmin()) {
                                <button class="btn small danger" [disabled]="busy()" (click)="removeFee(f)">Delete</button>
                              }
                            </td>
                          </tr>
                        }
                      </tbody>
                    </table>
                  } @else {
                    <p class="muted">No fees yet.</p>
                  }

                  @if (canEditRates(c.product)) {
                    <form [formGroup]="feeForm" (ngSubmit)="addFee(c)" style="margin-top:12px">
                      <p class="sub">Add a fee: a flat amount in {{ c.product.CURRENCY }} or a percentage, never both.
                        Leave category blank for a fee that applies to every customer.</p>
                      <div class="grid">
                        <div class="field"><label>Fee ID *</label><input formControlName="feeId" maxlength="20"
                            [class.invalid]="feeForm.controls.feeId.touched && feeForm.controls.feeId.dirty && feeForm.controls.feeId.invalid">
                          <app-field-error [control]="feeForm.controls.feeId" [messages]="{ required: 'Enter a fee ID' }" /></div>
                        <div class="field"><label>Fee type *</label><input formControlName="feeType" maxlength="30" list="fee-types"
                            [class.invalid]="feeForm.controls.feeType.touched && feeForm.controls.feeType.dirty && feeForm.controls.feeType.invalid">
                          <datalist id="fee-types">@for (t of feeTypes; track t) { <option [value]="t"></option> }</datalist>
                          <app-field-error [control]="feeForm.controls.feeType" [messages]="{ required: 'Enter the fee type' }" /></div>
                        <div class="field"><label>Fee name *</label><input formControlName="feeName" maxlength="50"
                            [class.invalid]="feeForm.controls.feeName.touched && feeForm.controls.feeName.dirty && feeForm.controls.feeName.invalid">
                          <app-field-error [control]="feeForm.controls.feeName" [messages]="{ required: 'Enter the fee name' }" /></div>
                        <div class="field"><label>Charged as</label>
                          <div role="radiogroup" aria-label="Charged as" style="display:flex;gap:18px;align-items:center;min-height:38px">
                            <label style="display:flex;gap:6px;align-items:center;margin:0"><input type="radio" formControlName="basis" value="AMOUNT" style="width:auto"> Amount</label>
                            <label style="display:flex;gap:6px;align-items:center;margin:0"><input type="radio" formControlName="basis" value="PERCENT" style="width:auto"> Percent</label>
                          </div></div>
                        @if (feeForm.controls.basis.value === 'AMOUNT') {
                          <div class="field"><label>Amount ({{ c.product.CURRENCY }}) *</label>
                            <input type="number" min="0" [step]="feeStep(c.product.CURRENCY)" formControlName="amount"
                              [class.invalid]="feeForm.controls.amount.touched && feeForm.controls.amount.dirty && feeForm.controls.amount.invalid">
                            <app-field-error [control]="feeForm.controls.amount" [messages]="{ required: 'Enter the fee amount', min: 'Cannot be negative', decimals: feeDecimalsMessage(c.product.CURRENCY) }" /></div>
                        } @else {
                          <div class="field"><label>Percent (%) *</label>
                            <input type="number" min="0" max="100" step="0.01" formControlName="percent"
                              [class.invalid]="feeForm.controls.percent.touched && feeForm.controls.percent.dirty && feeForm.controls.percent.invalid">
                            <app-field-error [control]="feeForm.controls.percent" [messages]="{ required: 'Enter the fee percent', min: 'Cannot be negative', max: 'Must be at most 100%' }" /></div>
                        }
                        <div class="field"><label>Trigger event</label><input formControlName="trigger" maxlength="50" list="fee-triggers">
                          <datalist id="fee-triggers">@for (t of feeTriggers; track t) { <option [value]="t"></option> }</datalist></div>
                        <div class="field"><label>Customer category</label>
                          <select formControlName="category">
                            <option value="">All customers</option>
                            @for (cat of rateCategories; track cat.code) { <option [value]="cat.code">{{ cat.name }}</option> }
                          </select></div>
                        <div class="field"><label>Effective from</label><input type="date" formControlName="effectiveDate"></div>
                        <div class="field"><label>Expires on</label><input type="date" formControlName="expiryDate"></div>
                      </div>
                      <button class="btn" [disabled]="feeForm.invalid || busy()">{{ busy() ? 'Saving…' : 'Add fee' }}</button>
                    </form>
                  }
                </td></tr>
              }
            } @empty {
              @if (!loading()) { <tr><td colspan="5" class="muted">No products yet.</td></tr> }
            }
          </tbody>
        </table>
      </div>
    }

    @for (c of cards(); track c.product.PRODUCT_CODE) {
      <div class="card">
        <div class="spread">
          <div>
            <h2 style="margin:0">{{ c.product.PRODUCT_NAME }}</h2>
            <span class="muted mono">{{ c.product.PRODUCT_CODE }}</span>
          </div>
          <span class="chip">{{ typeName(c.product.PRODUCT_TYPE) }}</span>
        </div>
        <div class="grid" style="margin:14px 0">
          <div><div class="muted">{{ c.product.PRODUCT_TYPE === 'SAVINGS' ? 'Minimum balance' : 'Amount' }}</div>
            {{ c.product.MIN_AMOUNT | money:c.product.CURRENCY }}{{ c.product.MAX_AMOUNT ? ' – ' + (c.product.MAX_AMOUNT | money:c.product.CURRENCY) : '' }}</div>
          @if (c.product.MIN_RATE != null || c.product.MAX_RATE != null) {
            <div><div class="muted">Rate range</div>{{ c.product.MIN_RATE ?? '-' }}% – {{ c.product.MAX_RATE ?? '-' }}%</div>
          }
          @if (c.product.DEFAULT_COMPOUNDING_FREQUENCY) {
            <div><div class="muted">Interest credited</div>{{ c.product.DEFAULT_COMPOUNDING_FREQUENCY }}</div>
          }
        </div>
        @if (c.rates.length) {
          <table>
            <thead><tr><th>Category</th><th>Tenure (months)</th><th>Base rate</th><th>Extra</th><th>Effective rate</th></tr></thead>
            <tbody>
              @for (r of c.rates; track r.RATE_ID) {
                <tr>
                  <td>{{ categoryName(r.CATEGORY_CODE) }}</td>
                  <td>{{ tenure(r) }}</td>
                  <td>{{ r.BASE_RATE | number:'1.2-2' }}%</td>
                  <td>{{ r.ADDITIONAL_RATE_PERCENT ? '+' + (r.ADDITIONAL_RATE_PERCENT | number:'1.2-2') + '%' : '-' }}</td>
                  <td><strong>{{ (r.EFFECTIVE_RATE ?? r.BASE_RATE + (r.ADDITIONAL_RATE_PERCENT ?? 0)) | number:'1.2-2' }}%</strong></td>
                </tr>
              }
            </tbody>
          </table>
        } @else {
          <p class="muted">No published rates yet.</p>
        }
      </div>
    } @empty {
      @if (!loading() && !error()) { <p class="muted">No active products right now.</p> }
    }
  `
})
export class ProductsPage {
  private readonly api = inject(ApiService);
  private readonly auth = inject(AuthService);
  private readonly fb = inject(FormBuilder);
  protected readonly isStaff = computed(() => this.auth.role() === 'ADMIN' || this.auth.role() === 'BANK_OFFICER');
  /** Officers prepare drafts and rate rows; only an admin publishes or withdraws a product. */
  protected readonly isAdmin = computed(() => this.auth.role() === 'ADMIN');
  protected readonly rateCategories = RATE_CATEGORIES;
  protected readonly compoundingOptions = COMPOUNDING;
  protected readonly feeTypes = FEE_TYPES;
  protected readonly feeTriggers = FEE_TRIGGERS;
  /** Fee actions report inline, in the fee block, not at the top of the page. */
  protected readonly feeError = signal('');
  protected readonly feeMessage = signal('');
  /** PRODUCT_CODE whose rate rows are expanded in the Manage products table, if any. */
  protected readonly openRates = signal<string | null>(null);
  /** Every product the caller may see (staff: all statuses), with its rate rows. */
  protected readonly allCards = signal<ProductCard[]>([]);
  protected readonly cards = computed(() => this.allCards().filter(c => c.product.STATUS === 'ACTIVE'));
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly message = signal('');

  protected readonly form = this.fb.nonNullable.group({
    type: ['FD' as 'SAVINGS' | 'FD', Validators.required],
    code: ['', Validators.required],
    id: ['', Validators.required],
    name: ['', Validators.required],
    currency: ['INR', [Validators.required, Validators.pattern(/^[A-Za-z]{3}$/)]],
    compounding: ['QUARTERLY' as CompoundingFrequency, Validators.required],
    effectiveDate: [today(), Validators.required],
    minAmount: [null as number | null, [Validators.required, Validators.min(0)]],
    maxAmount: [null as number | null, [Validators.required, Validators.min(0)]],
    minRate: [null as number | null, [Validators.required, Validators.min(0)]],
    maxRate: [null as number | null, [Validators.required, Validators.min(0)]]
  }, { validators: [ordered('minAmount', 'maxAmount', 'amountRange'), ordered('minRate', 'maxRate', 'rateRange')] });

  protected readonly rateForm = this.fb.nonNullable.group({
    rateId: ['', [Validators.required, Validators.maxLength(20)]],
    category: [''],
    minTenure: [null as number | null],
    maxTenure: [null as number | null],
    minAmount: [null as number | null, [Validators.required, Validators.min(0)]],
    maxAmount: [null as number | null, [Validators.required, Validators.min(0)]],
    baseRate: [null as number | null, [Validators.required, Validators.min(0)]],
    additional: [null as number | null],
    effectiveDate: [today()],
    expiryDate: ['']
  }, { validators: [ordered('minAmount', 'maxAmount', 'amountRange'), ordered('minTenure', 'maxTenure', 'tenureRange')] });

  protected readonly feeForm = this.fb.nonNullable.group({
    feeId: ['', [Validators.required, Validators.maxLength(20)]],
    feeType: ['', [Validators.required, Validators.maxLength(30)]],
    feeName: ['', [Validators.required, Validators.maxLength(50)]],
    basis: ['AMOUNT' as 'AMOUNT' | 'PERCENT'],
    amount: [null as number | null, [Validators.required, Validators.min(0)]],
    percent: [null as number | null, [Validators.min(0), Validators.max(100)]],
    trigger: [''],
    category: [''],
    effectiveDate: [today()],
    expiryDate: ['']
  }, { validators: [feeValueRequired] });

  constructor() {
    // only the chosen value is required; the other one is cleared so it can't be sent
    this.feeForm.controls.basis.valueChanges.subscribe(basis => {
      const [on, off] = basis === 'PERCENT'
        ? [this.feeForm.controls.percent, this.feeForm.controls.amount]
        : [this.feeForm.controls.amount, this.feeForm.controls.percent];
      on.addValidators(Validators.required);
      off.removeValidators(Validators.required);
      off.reset(null);
      on.updateValueAndValidity();
    });
    this.load();
  }

  private load(): void {
    this.loading.set(true);
    this.api.products().subscribe({
      next: page => {
        // customers only ever see active products; staff also manage drafts and withdrawn ones
        const visible = this.isStaff() ? page.items : page.items.filter(p => p.STATUS === 'ACTIVE');
        const rates$ = visible.length ? forkJoin(visible.map(p => this.api.productRates(p.PRODUCT_CODE))) : of([] as ProductRate[][]);
        // the fee list is staff-only: guests and customers never ask for it
        // a failed fee list must not hide the products and rates: the fee block says what went wrong instead
        const noFees = { items: [] as ProductFee[] };
        const fees$ = this.isStaff()
          ? this.api.productFees().pipe(catchError(e => { this.feeError.set(errorMessage(e)); return of(noFees); }))
          : of(noFees);
        forkJoin([rates$, fees$]).subscribe({
          next: ([rates, fees]) => {
            this.allCards.set(visible.map((product, i) => ({
              product, rates: rates[i], fees: fees.items.filter(f => f.PRODUCT_CODE === product.PRODUCT_CODE)
            })));
            this.loading.set(false);
          },
          error: e => this.fail(e)
        });
      },
      error: e => this.fail(e)
    });
  }

  protected addProduct(): void {
    if (this.form.invalid) { return; }
    const v = this.form.getRawValue();
    this.run(() => this.api.createProduct({
      PRODUCT_CODE: v.code.trim().toUpperCase(), PRODUCT_ID: v.id.trim(), PRODUCT_NAME: v.name.trim(),
      PRODUCT_TYPE: v.type, CURRENCY: v.currency.trim().toUpperCase(),
      MIN_AMOUNT: num(v.minAmount), MAX_AMOUNT: num(v.maxAmount), MIN_RATE: num(v.minRate), MAX_RATE: num(v.maxRate),
      DEFAULT_COMPOUNDING_FREQUENCY: v.compounding, EFFECTIVE_DATE: v.effectiveDate, STATUS: 'DRAFT'
    }), `Draft ${v.code.trim().toUpperCase()} added. Configure its rate rows, then activate it.`,
      () => this.form.reset({ type: v.type, currency: 'INR', compounding: 'QUARTERLY', effectiveDate: today() }));
  }

  protected activate(p: Product): void {
    this.run(() => this.api.changeProductStatus(p.PRODUCT_CODE, 'ACTIVE', 'Activated from Bank products'), `${p.PRODUCT_CODE} is now active.`);
  }

  protected remove(p: Product): void {
    if (!confirm(inLanguage(`Remove draft ${p.PRODUCT_CODE}? Its rate rows are removed with it.`))) { return; }
    this.run(() => this.api.deleteProduct(p.PRODUCT_CODE), `${p.PRODUCT_CODE} removed.`);
  }

  /**
   * Who may add rate rows, mirroring product-service: an admin on any product; a bank officer on drafts only
   * (pricing a live product is the admin's job). Removing a row is admin-only.
   */
  protected canEditRates(p: Product): boolean {
    return this.isAdmin() || (this.isStaff() && (p.STATUS === 'DRAFT' || p.STATUS === 'UNDER_ESTABLISHMENT'));
  }

  protected toggleRates(c: ProductCard): void {
    if (this.openRates() === c.product.PRODUCT_CODE) { this.openRates.set(null); return; }
    this.openRates.set(c.product.PRODUCT_CODE);
    this.resetRateForm(c.product, c.rates.length + 1);
    this.resetFeeForm(c.product, c.fees.length + 1);
    this.feeError.set('');
    this.feeMessage.set('');
  }

  protected addFee(c: ProductCard): void {
    if (this.feeForm.invalid) { return; }
    const v = this.feeForm.getRawValue();
    const feeId = v.feeId.trim().toUpperCase();
    const percent = v.basis === 'PERCENT';
    this.runFee(() => this.api.createProductFee({
      FEE_RATE_ID: feeId, PRODUCT_CODE: c.product.PRODUCT_CODE, CATEGORY_CODE: v.category || null,
      FEE_TYPE: v.feeType.trim().toUpperCase(), FEE_NAME: v.feeName.trim(),
      FEE_AMOUNT: percent ? null : num(v.amount), FEE_PERCENT: percent ? num(v.percent) : null,
      TRIGGER_EVENT: v.trigger.trim().toUpperCase() || null,
      EFFECTIVE_DATE: v.effectiveDate || null, EXPIRY_DATE: v.expiryDate || null
    }), `Fee ${feeId} added to ${c.product.PRODUCT_CODE}.`, () => this.resetFeeForm(c.product, c.fees.length + 2));
  }

  protected removeFee(f: ProductFee): void {
    if (!confirm(inLanguage(`Delete fee ${f.FEE_RATE_ID}?`))) { return; }
    this.runFee(() => this.api.deleteProductFee(f.FEE_RATE_ID), `Fee ${f.FEE_RATE_ID} deleted.`);
  }

  /** Suggests the next fee ID (e.g. FD-INR-F4), kept within the 20-character limit. */
  private resetFeeForm(product: Product, n: number): void {
    const suffix = `-F${n}`;
    this.feeForm.controls.amount.setValidators([Validators.required, Validators.min(0), maxDecimals(feeDecimals(product.CURRENCY))]);
    this.feeForm.reset({ feeId: product.PRODUCT_CODE.slice(0, 20 - suffix.length) + suffix, feeType: '', feeName: '',
      basis: 'AMOUNT', amount: null, percent: null, trigger: '', category: '', effectiveDate: today(), expiryDate: '' });
  }

  /** "₹200.00" for a flat fee in the product's currency, "1.00%" for a percentage. */
  protected feeValue(f: ProductFee, currency: string): string {
    if (f.FEE_AMOUNT != null) { return formatMoney(f.FEE_AMOUNT, currency); }
    if (f.FEE_PERCENT != null) { return `${Number(f.FEE_PERCENT).toFixed(2)}%`; }
    return '-';
  }

  /** The amount input steps by the smallest fee product-service can store: 1 for JPY, 0.01 for INR and KWD. */
  protected feeStep(currency: string): string {
    const d = feeDecimals(currency);
    return d === 0 ? '1' : (1 / 10 ** d).toFixed(d);
  }

  protected feeDecimalsMessage(currency: string): string {
    const d = feeDecimals(currency);
    return d === 0 ? `${currency} fees must be whole amounts` : `Fee amounts can have at most ${d} decimal places`;
  }

  private runFee(action: () => import('rxjs').Observable<unknown>, ok: string, after?: () => void): void {
    this.busy.set(true);
    this.feeError.set('');
    this.feeMessage.set('');
    action().subscribe({
      next: () => { this.feeMessage.set(ok); this.busy.set(false); after?.(); this.load(); },
      error: e => { this.feeError.set(errorMessage(e)); this.busy.set(false); }
    });
  }

  protected addRate(c: ProductCard): void {
    if (this.rateForm.invalid) { return; }
    const v = this.rateForm.getRawValue();
    const fd = c.product.PRODUCT_TYPE === 'FD';
    const rateId = v.rateId.trim().toUpperCase();
    this.run(() => this.api.createProductRate({
      RATE_ID: rateId, PRODUCT_CODE: c.product.PRODUCT_CODE, CATEGORY_CODE: v.category || null,
      MIN_TENURE_MONTHS: fd ? num(v.minTenure) : null, MAX_TENURE_MONTHS: fd ? num(v.maxTenure) : null,
      MIN_AMOUNT: num(v.minAmount), MAX_AMOUNT: num(v.maxAmount),
      BASE_RATE: Number(v.baseRate), ADDITIONAL_RATE_PERCENT: num(v.additional),
      EFFECTIVE_DATE: v.effectiveDate || null, EXPIRY_DATE: v.expiryDate || null
    }), `Rate row ${rateId} added to ${c.product.PRODUCT_CODE}.`,
      () => this.resetRateForm(c.product, c.rates.length + 2));
  }

  protected removeRate(r: ProductRate): void {
    if (!confirm(inLanguage(`Remove rate row ${r.RATE_ID}?`))) { return; }
    this.run(() => this.api.deleteProductRate(r.RATE_ID), `Rate row ${r.RATE_ID} removed.`);
  }

  /** Suggests the next rate ID (e.g. FD_GOLD-R1), kept within the 20-character limit. */
  /** A new row starts with the product's own amount limits, the widest a row may cover. */
  private resetRateForm(product: Product, n: number): void {
    const code = product.PRODUCT_CODE, suffix = `-R${n}`;
    // tenure is only on FD rows, so only they require it (same rule as product-service)
    const fd = product.PRODUCT_TYPE === 'FD';
    const whole = Validators.pattern(/^\d+$/);
    this.rateForm.controls.minTenure.setValidators(fd ? [Validators.required, Validators.min(0), whole] : null);
    this.rateForm.controls.maxTenure.setValidators(fd ? [Validators.required, Validators.min(1), whole] : null);
    this.rateForm.reset({ rateId: code.slice(0, 20 - suffix.length) + suffix, category: '', effectiveDate: today(), expiryDate: '',
      minAmount: product.MIN_AMOUNT ?? null, maxAmount: product.MAX_AMOUNT ?? null });
  }

  protected withdraw(p: Product): void {
    if (!confirm(inLanguage(`Withdraw ${p.PRODUCT_CODE}? It stops being offered; its history is kept.`))) { return; }
    this.run(() => this.api.changeProductStatus(p.PRODUCT_CODE, 'WITHDRAWN', 'Withdrawn from Bank products'), `${p.PRODUCT_CODE} withdrawn.`);
  }

  private run(action: () => import('rxjs').Observable<unknown>, ok: string, after?: () => void): void {
    this.busy.set(true);
    this.error.set('');
    this.message.set('');
    action().subscribe({
      next: () => { this.message.set(ok); this.busy.set(false); after?.(); this.load(); },
      error: e => { this.error.set(errorMessage(e)); this.busy.set(false); }
    });
  }

  protected typeName(type: string): string {
    return ({ FD: 'Fixed deposit', SAVINGS: 'Savings account' } as Record<string, string>)[type] ?? type;
  }

  protected categoryName(code: string | null): string {
    if (!code) { return 'All customers'; }
    return code.charAt(0) + code.slice(1).toLowerCase().replace(/_/g, ' ');
  }

  protected tenure(r: ProductRate): string {
    if (r.MIN_TENURE_MONTHS == null && r.MAX_TENURE_MONTHS == null) { return 'Any'; }
    return `${r.MIN_TENURE_MONTHS ?? 0} – ${r.MAX_TENURE_MONTHS ?? '∞'}`;
  }

  protected amountRange(r: ProductRate, currency: string): string {
    if (r.MIN_AMOUNT == null && r.MAX_AMOUNT == null) { return 'Any'; }
    return `${r.MIN_AMOUNT != null ? formatMoney(r.MIN_AMOUNT, currency) : '0'} – ${r.MAX_AMOUNT != null ? formatMoney(r.MAX_AMOUNT, currency) : '∞'}`;
  }

  private fail(e: unknown): void {
    this.error.set(errorMessage(e));
    this.loading.set(false);
  }
}
