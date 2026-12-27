import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../core/auth.service';
import { saveBlob } from '../core/download';
import { errorMessage } from '../core/errors';
import { FdApi } from '../core/fd-api.service';
import { PortfolioLine, ProductSummary } from '../core/fd.models';
import { MoneyPipe } from '../core/money';

/**
 * Lab L21 reports. Staff get the bank-wide FD summary, and can look up any customer's portfolio.
 * A customer gets their own portfolio only (the server enforces this too).
 */
@Component({
  selector: 'app-reports',
  imports: [FormsModule, DatePipe, DecimalPipe, MoneyPipe],
  template: `
    <h1>Reports</h1>
    <p class="sub">{{ isStaff() ? 'Bank-wide fixed deposit figures, and any customer’s portfolio.' : 'Your fixed deposit portfolio.' }}</p>

    @if (error()) { <div class="alert error">{{ error() }}</div> }

    @if (isStaff()) {
      <div class="card">
        <div class="spread">
          <h2>FD summary by product</h2>
          <button class="btn ghost small" [disabled]="busy()" (click)="downloadSummary()">Download CSV</button>
        </div>
        <p class="muted">Totals cover active accounts only. The account count includes closed and matured ones.</p>
        <table>
          <thead>
            <tr>
              <th>Product</th><th class="num">Accounts</th><th class="num">Active</th>
              <th class="num">Active principal</th><th class="num">Accrued interest</th>
            </tr>
          </thead>
          <tbody>
            @for (r of summary(); track r.productCode) {
              <tr>
                <td class="mono">{{ r.productCode }}</td>
                <td class="num">{{ r.totalAccounts }}</td>
                <td class="num">{{ r.activeAccounts }}</td>
                <td class="num">{{ r.activePrincipal | number:'1.2-2' }}</td>
                <td class="num">{{ r.activeAccruedInterest | number:'1.2-2' }}</td>
              </tr>
            } @empty {
              <tr><td colspan="5" class="muted">No fixed deposits yet.</td></tr>
            }
          </tbody>
        </table>
      </div>
    }

    <div class="card">
      <div class="spread">
        <h2>{{ isStaff() ? 'Customer portfolio' : 'My portfolio' }}</h2>
        <button class="btn ghost small" [disabled]="busy() || lines().length === 0" (click)="downloadPortfolio()">Download CSV</button>
      </div>
      @if (isStaff()) {
        <form class="toolbar" (ngSubmit)="lookupCustomer()">
          <div class="field">
            <label for="cust">Customer ID</label>
            <input id="cust" name="cust" [(ngModel)]="custId" placeholder="CUST00000001" [class.invalid]="!!custError">
            @if (custError) { <div class="err-text">{{ custError }}</div> }
          </div>
          <button class="btn small" type="submit" [disabled]="busy()">Show portfolio</button>
        </form>
      }
      <table>
        <thead>
          <tr>
            <th>Account</th><th>Product</th><th>Status</th>
            <th class="num">Principal</th><th class="num">Accrued interest</th>
            <th>Opened</th><th>Matures</th>
          </tr>
        </thead>
        <tbody>
          @for (l of lines(); track l.acctNum) {
            <tr>
              <td class="mono">{{ l.acctNum }}</td>
              <td>{{ l.productCode }}</td>
              <td><span class="chip {{ l.status }}">{{ l.status }}</span></td>
              <td class="num">{{ l.principal | money:l.currency }}</td>
              <td class="num">{{ l.accruedInterest | money:l.currency }}</td>
              <td>{{ l.openDate | date:'d MMM y' }}</td>
              <td>{{ l.maturityDate | date:'d MMM y' }}</td>
            </tr>
          } @empty {
            <tr><td colspan="7" class="muted">{{ portfolioLoaded() ? 'No fixed deposits for this customer.' : (isStaff() ? 'Enter a customer ID to see their portfolio.' : 'Loading…') }}</td></tr>
          }
        </tbody>
      </table>
    </div>
  `
})
export class ReportsPage implements OnInit {
  private readonly fd = inject(FdApi);
  private readonly auth = inject(AuthService);

  protected readonly isStaff = computed(() => this.auth.role() !== 'CUSTOMER');
  protected readonly summary = signal<ProductSummary[]>([]);
  protected readonly lines = signal<PortfolioLine[]>([]);
  protected readonly portfolioLoaded = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected custId = '';
  protected custError = '';

  private shownCustomer: string | null = null;

  ngOnInit(): void {
    if (this.isStaff()) {
      this.busy.set(true);
      this.fd.fdSummary().subscribe({
        next: s => { this.summary.set(s); this.busy.set(false); },
        error: e => { this.error.set(errorMessage(e)); this.busy.set(false); },
      });
    } else {
      this.loadPortfolio(null);
    }
  }

  protected lookupCustomer(): void {
    const id = this.custId.trim();
    this.custError = id ? '' : 'Enter the customer ID.';
    if (!id) { return; }
    this.loadPortfolio(id);
  }

  protected downloadSummary(): void {
    this.busy.set(true);
    this.fd.fdSummaryCsv().subscribe({
      next: blob => { saveBlob(blob, 'fd-summary.csv'); this.busy.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.busy.set(false); },
    });
  }

  protected downloadPortfolio(): void {
    this.busy.set(true);
    this.fd.portfolioCsv(this.shownCustomer).subscribe({
      next: blob => { saveBlob(blob, 'customer-portfolio.csv'); this.busy.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.busy.set(false); },
    });
  }

  private loadPortfolio(custId: string | null): void {
    this.busy.set(true);
    this.error.set('');
    this.shownCustomer = custId;
    this.fd.portfolio(custId).subscribe({
      next: lines => { this.lines.set(lines); this.portfolioLoaded.set(true); this.busy.set(false); },
      error: e => { this.lines.set([]); this.portfolioLoaded.set(true); this.error.set(errorMessage(e)); this.busy.set(false); },
    });
  }
}
