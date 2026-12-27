import { DecimalPipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { forkJoin, of } from 'rxjs';
import { catchError } from 'rxjs/operators';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { errorMessage, today } from '../core/errors';
import { Product, ProductRate } from '../core/models';

interface RateCard {
  product: Product;
  /** Rows for all customers (no category, or GENERAL): the rates by tenure and amount. */
  general: ProductRate[];
  /** Category rows: the extra a category adds on top of the general rate. */
  extras: ProductRate[];
}

/**
 * Public FD interest rates, like a bank's published rate card: the ACTIVE fixed deposit products and the rate rows
 * in force today. Read-only and open to guests; managing products stays on the staff Bank products page.
 */
@Component({
  selector: 'app-rates',
  imports: [RouterLink, DecimalPipe],
  template: `
    <h1>Fixed deposit interest rates</h1>
    <p class="sub">Our current FD products and rates, per year. Rates are fixed for the whole term when your deposit opens.</p>

    @if (error()) { <div class="alert error">{{ error() }}</div> }

    @if (loading()) {
      <div class="card muted">Loading rates…</div>
    } @else if (cards().length === 0 && !error()) {
      <div class="card muted">No fixed deposit products are open right now.</div>
    } @else {
      @for (c of cards(); track c.product.PRODUCT_CODE) {
        <section class="card rate-card">
          <div class="spread">
            <div>
              <h2>{{ c.product.PRODUCT_NAME }}</h2>
              <p class="muted head">{{ c.product.CURRENCY }} · interest compounded {{ frequency(c.product.DEFAULT_COMPOUNDING_FREQUENCY) }}</p>
            </div>
            <a class="btn small" routerLink="/calculator" [queryParams]="{ product: c.product.PRODUCT_CODE }">Calculate returns</a>
          </div>

          @if (c.general.length) {
            <table>
              <thead><tr><th>Tenure</th><th>Deposit amount</th><th class="num">Rate (% p.a.)</th></tr></thead>
              <tbody>
                @for (r of c.general; track r.RATE_ID) {
                  <tr>
                    <td>{{ tenure(r) }}</td>
                    <td>{{ amount(r.MIN_AMOUNT ?? c.product.MIN_AMOUNT, r.MAX_AMOUNT ?? c.product.MAX_AMOUNT, c.product.CURRENCY) }}</td>
                    <td class="num"><b>{{ rateOf(r) | number:'1.2-2' }}%</b></td>
                  </tr>
                }
              </tbody>
            </table>
          } @else if (c.product.MIN_RATE != null && c.product.MAX_RATE != null) {
            <p class="range">{{ c.product.MIN_RATE | number:'1.2-2' }}% to {{ c.product.MAX_RATE | number:'1.2-2' }}% p.a.</p>
            <p class="hint">The exact rate depends on the tenure and amount. Use the calculator for a quote.</p>
          }

          @if (c.extras.length) {
            <div class="extras">
              <b>Extra rates</b>
              <ul>
                @for (r of c.extras; track r.RATE_ID) {
                  <li>{{ categoryName(r.CATEGORY_CODE) }}: +{{ r.ADDITIONAL_RATE_PERCENT | number:'1.2-2' }}%@if (ownTenure(r, c)) { <span class="muted"> ({{ tenure(r) }})</span> }</li>
                }
              </ul>
            </div>
          }

          <p class="hint foot">
            @if (c.product.MIN_AMOUNT != null) { Minimum deposit {{ money(c.product.MIN_AMOUNT, c.product.CURRENCY) }}. }
            @if (c.product.MAX_RATE != null) { Rates including extras are capped at {{ c.product.MAX_RATE | number:'1.2-2' }}% p.a. }
          </p>
        </section>
      }

      <div class="card cta">
        @if (auth.isLoggedIn()) {
          <p>Ready to invest? <a routerLink="/fd/new">Open a fixed deposit</a>.</p>
        } @else {
          <p><a routerLink="/register">Open an account</a> or <a routerLink="/login">sign in</a> to open a fixed deposit.</p>
        }
      </div>
    }
  `,
  styles: [`
    .rate-card { margin-bottom: 16px; }
    .rate-card h2 { margin-bottom: 2px; }
    .head { margin: 0 0 12px; }
    .range { font-size: 1.25rem; font-weight: 700; margin: 8px 0 4px; }
    .extras { margin-top: 12px; }
    .extras ul { margin: 6px 0 0; padding-left: 20px; }
    .foot { margin-top: 12px; }
    .cta p { margin: 0; }
  `]
})
export class RatesPage {
  private readonly api = inject(ApiService);
  protected readonly auth = inject(AuthService);
  protected readonly loading = signal(true);
  protected readonly error = signal('');
  protected readonly cards = signal<RateCard[]>([]);

  constructor() {
    const day = today();
    this.api.products().subscribe({
      next: page => {
        const open = page.items.filter(p => p.PRODUCT_TYPE === 'FD' && p.STATUS === 'ACTIVE'
          && (!p.EFFECTIVE_DATE || p.EFFECTIVE_DATE <= day));
        if (!open.length) { this.loading.set(false); return; }
        // a product whose rates fail to load still shows, with its advertised range
        forkJoin(open.map(p => this.api.productRates(p.PRODUCT_CODE).pipe(catchError(() => of([] as ProductRate[])))))
          .subscribe(all => {
            this.cards.set(open.map((product, i) => {
              const live = all[i]
                .filter(r => (!r.EFFECTIVE_DATE || r.EFFECTIVE_DATE <= day) && (!r.EXPIRY_DATE || r.EXPIRY_DATE >= day))
                .sort((a, b) => (a.MIN_TENURE_MONTHS ?? 0) - (b.MIN_TENURE_MONTHS ?? 0) || (a.MIN_AMOUNT ?? 0) - (b.MIN_AMOUNT ?? 0));
              const isGeneral = (r: ProductRate) => !r.CATEGORY_CODE || r.CATEGORY_CODE === 'GENERAL';
              return { product, general: live.filter(isGeneral), extras: live.filter(r => !isGeneral(r) && r.ADDITIONAL_RATE_PERCENT != null) };
            }));
            this.loading.set(false);
          });
      },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); }
    });
  }

  /** A general row's rate: EFFECTIVE_RATE when the service worked it out, otherwise base plus additional. */
  protected rateOf(r: ProductRate): number {
    return r.EFFECTIVE_RATE ?? Number(r.BASE_RATE) + Number(r.ADDITIONAL_RATE_PERCENT ?? 0);
  }

  /** An extra's tenure is worth showing only when it differs from the general rates' tenure. */
  protected ownTenure(r: ProductRate, c: RateCard): boolean {
    const text = this.tenure(r);
    return text !== 'Any tenure' && !c.general.some(g => this.tenure(g) === text);
  }

  protected tenure(r: ProductRate): string {
    const min = r.MIN_TENURE_MONTHS || null, max = r.MAX_TENURE_MONTHS;
    if (min == null && max == null) { return 'Any tenure'; }
    if (min == null) { return `Up to ${months(max!)}`; }
    if (max == null) { return `${months(min)} and above`; }
    return min === max ? months(min) : `${months(min)} to ${months(max)}`;
  }

  protected amount(min: number | undefined, max: number | undefined, currency: string): string {
    if (min == null && max == null) { return 'Any amount'; }
    if (min == null) { return `Up to ${this.money(max!, currency)}`; }
    if (max == null) { return `${this.money(min, currency)} and above`; }
    return `${this.money(min, currency)} to ${this.money(max, currency)}`;
  }

  protected money(value: number, currency: string): string {
    try {
      return new Intl.NumberFormat('en-IN', { style: 'currency', currency, maximumFractionDigits: 0 }).format(Number(value));
    } catch {
      return `${currency} ${Number(value).toLocaleString('en-IN')}`;
    }
  }

  protected frequency(value: string | undefined): string {
    return ({ MONTHLY: 'monthly', QUARTERLY: 'quarterly', HALF_YEARLY: 'half-yearly', ANNUALLY: 'annually' } as Record<string, string>)[value ?? ''] ?? 'quarterly';
  }

  protected categoryName(code: string | null): string {
    if (!code) { return 'All customers'; }
    return code.charAt(0) + code.slice(1).toLowerCase().replace(/_/g, ' ');
  }
}

function months(n: number): string {
  if (n % 12 === 0) { const y = n / 12; return y === 1 ? '1 year' : `${y} years`; }
  return n === 1 ? '1 month' : `${n} months`;
}
