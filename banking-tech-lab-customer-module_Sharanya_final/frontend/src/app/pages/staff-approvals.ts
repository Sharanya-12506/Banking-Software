import { inLanguage } from '../core/i18n';
import { Component, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { ApiService } from '../core/api.service';
import { SavingsAccount } from '../core/models';
import { errorMessage } from '../core/errors';
import { ApprovalActions } from '../components/approval-actions';
import { ClosureActions } from '../components/closure-actions';
import { MoneyPipe } from '../core/money';
import { FdApi } from '../core/fd-api.service';
import { FdOpenRequest } from '../core/fd.models';

/** Every new savings account waiting for a bank officer or admin, and every request to close one, oldest first. */
@Component({
  selector: 'app-staff-approvals',
  imports: [DatePipe, DecimalPipe, RouterLink, ApprovalActions, ClosureActions, MoneyPipe],
  template: `
    <h1>Approvals</h1>
    @if (error()) { <div class="alert error">{{ error() }}</div> }
    @if (message()) { <div class="alert ok">{{ message() }}</div> }

    <h2>Fixed deposits to approve</h2>
    <p class="sub">A customer's request is checked when it is sent. Approving books the deposit today and takes the amount from the chosen savings account.</p>
    <div class="card">
      <table>
        <thead><tr><th>Requested</th><th>Customer</th><th>Product</th><th style="text-align:right">Amount</th><th>Months</th><th>Pay from</th><th>Decision</th></tr></thead>
        <tbody>
          @for (r of fdRequests(); track r.requestId) {
            <tr>
              <td>{{ r.requestedAt | date:'d MMM y' }}</td>
              <td><a [routerLink]="['/staff/customers', r.custId]" class="mono">{{ r.custId }}</a></td>
              <td>{{ r.productCode }}<div class="hint mono">{{ r.rateId }}</div></td>
              <td style="text-align:right">{{ r.principal | money:(r.currencyCode ?? 'INR') }}</td>
              <td>{{ r.tenureMonths }}</td>
              <td>{{ r.fundingAccountNum ?? 'Paid at branch' }}</td>
              <td class="row">
                <button class="btn small" [disabled]="busy()" (click)="approveFd(r)">Approve</button>
                <button class="btn small ghost" [disabled]="busy()" (click)="rejectFd(r)">Reject</button>
              </td>
            </tr>
          } @empty {
            <tr><td colspan="7" class="muted">{{ loaded() ? 'No fixed deposit requests waiting.' : 'Loading…' }}</td></tr>
          }
        </tbody>
      </table>
    </div>

    <h2>Accounts to approve</h2>
    <p class="sub">New savings accounts stay inactive until approved. The customer's KYC has to be verified first.</p>
    <div class="card">
      <table>
        <thead><tr><th>Requested</th><th>Account</th><th>Customer</th><th>Currency</th><th>Rate</th><th>Decision</th></tr></thead>
        <tbody>
          @for (a of pending(); track a.acctNum) {
            <tr>
              <td>{{ a.openDate | date:'d MMM y' }}</td>
              <td class="mono">{{ a.acctNum }}</td>
              <td><a [routerLink]="['/staff/customers', a.custId]">{{ a.custName }}</a> <span class="muted mono">{{ a.custId }}</span></td>
              <td>{{ a.currencyCode }}</td>
              <td>{{ a.interestRate | number:'1.2-2' }}%</td>
              <td><app-approval-actions [account]="a" (decided)="onDecided($event)" /></td>
            </tr>
          } @empty {
            <tr><td colspan="6" class="muted">{{ loaded() ? 'Nothing waiting for approval.' : 'Loading…' }}</td></tr>
          }
        </tbody>
      </table>
    </div>

    <h2>Accounts to close</h2>
    <p class="sub">Interest up to yesterday is credited on closing, then the balance is paid out in cash or moved to another
      of the customer's accounts in the same currency.</p>
    <div class="card">
      <table>
        <thead><tr><th>Requested</th><th>Account</th><th>Customer</th><th style="text-align:right">Balance</th><th>Decision</th></tr></thead>
        <tbody>
          @for (a of closures(); track a.acctNum) {
            <tr>
              <td>{{ a.closeRequestedDate | date:'d MMM y' }}</td>
              <td class="mono">{{ a.acctNum }}</td>
              <td><a [routerLink]="['/staff/customers', a.custId]">{{ a.custName }}</a> <span class="muted mono">{{ a.custId }}</span></td>
              <td style="text-align:right">{{ a.balance | money:a.currencyCode:a.currencyDecimals }}
                <div class="hint">+ {{ a.accruedInterest | money:a.currencyCode:a.currencyDecimals }} interest so far</div></td>
              <td><app-closure-actions [account]="a" (decided)="onClosure($event)" /></td>
            </tr>
          } @empty {
            <tr><td colspan="5" class="muted">{{ loaded() ? 'No requests to close an account.' : 'Loading…' }}</td></tr>
          }
        </tbody>
      </table>
    </div>
  `
})
export class StaffApprovalsPage {
  private readonly api = inject(ApiService);
  private readonly fd = inject(FdApi);
  protected readonly fdRequests = signal<FdOpenRequest[]>([]);
  protected readonly busy = signal(false);
  protected readonly pending = signal<SavingsAccount[]>([]);
  protected readonly closures = signal<SavingsAccount[]>([]);
  protected readonly loaded = signal(false);
  protected readonly error = signal('');
  protected readonly message = signal('');

  constructor() { this.load(); }

  protected onDecided(a: SavingsAccount): void {
    this.message.set(`${a.acctNum} for ${a.custName} ${a.status === 'ACTIVE' ? 'approved' : 'rejected'}.`);
    this.load();
  }

  protected approveFd(r: FdOpenRequest): void {
    if (!confirm(inLanguage(`Approve the ${r.productCode} deposit of ${r.principal} for ${r.custId}? It is booked today.`))) { return; }
    this.decideFd(this.fd.approveOpenRequest(r.requestId), `Request #${r.requestId} approved and the deposit booked.`);
  }

  protected rejectFd(r: FdOpenRequest): void {
    const reason = prompt(inLanguage(`Why is request #${r.requestId} rejected? The customer will see this.`))?.trim();
    if (!reason) { return; }
    this.decideFd(this.fd.rejectOpenRequest(r.requestId, reason), `Request #${r.requestId} rejected.`);
  }

  private decideFd(call: ReturnType<FdApi['approveOpenRequest']>, done: string): void {
    this.busy.set(true);
    this.error.set('');
    call.subscribe({
      next: () => { this.message.set(done); this.busy.set(false); this.load(); },
      error: e => { this.error.set(errorMessage(e)); this.busy.set(false); },
    });
  }

  protected onClosure(a: SavingsAccount): void {
    this.message.set(`${a.acctNum} for ${a.custName} ${a.status === 'CLOSED' ? 'closed' : 'kept open; the customer will see your reason'}.`);
    this.load();
  }

  private load(): void {
    this.fd.openRequests('PENDING_APPROVAL').subscribe({ next: rows => this.fdRequests.set(rows), error: e => this.error.set(errorMessage(e)) });
    this.api.closureRequests().subscribe({ next: rows => this.closures.set(rows), error: e => this.error.set(errorMessage(e)) });
    this.api.pendingSavings().subscribe({
      next: rows => { this.pending.set(rows); this.loaded.set(true); },
      error: e => { this.error.set(errorMessage(e)); this.loaded.set(true); }
    });
  }
}
