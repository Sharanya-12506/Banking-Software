import { inLanguage } from '../core/i18n';
import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { errorMessage } from '../core/errors';
import { FdApi } from '../core/fd-api.service';
import { FdAccountSummary, FdOpenRequest } from '../core/fd.models';

const PAGE_SIZE = 20;

/** Fixed deposits: a customer sees their own; staff see every account and can search by number. */
@Component({
  selector: 'app-fd-accounts',
  imports: [FormsModule, RouterLink, DatePipe, DecimalPipe],
  template: `
    <div class="spread">
      <div>
        <h1>Fixed deposits</h1>
        <p class="sub">{{ isStaff() ? 'Every fixed deposit in the bank. Search by account number or open a new one.' : 'Your fixed deposits.' }}</p>
      </div>
      <a class="btn" routerLink="/fd/new">Open a fixed deposit</a>
    </div>

    @if (isStaff() && waiting() > 0) {
      <div class="alert info"><a routerLink="/staff/approvals">{{ waiting() }} fixed deposit {{ waiting() === 1 ? 'request' : 'requests' }} waiting for approval →</a></div>
    }

    @if (error()) { <div class="alert error">{{ error() }}</div> }

    @if (!isStaff()) {
      <div class="card">
        <h2>My FD requests</h2>
        <table>
          <thead><tr><th>Requested</th><th>Product</th><th class="num">Amount</th><th>Months</th><th>Status</th><th></th></tr></thead>
          <tbody>
            @for (r of requests(); track r.requestId) {
              <tr>
                <td>{{ r.requestedAt | date:'d MMM y' }}</td>
                <td>{{ r.productCode }}</td>
                <td class="num">{{ r.principal | number:'1.2-2' }}</td>
                <td>{{ r.tenureMonths }}</td>
                <td><span class="chip {{ r.status }}">{{ r.status === 'PENDING_APPROVAL' ? 'WAITING' : r.status }}</span>
                  @if (r.rejectReason) { <div class="hint">{{ r.rejectReason }}</div> }</td>
                <td>
                  @if (r.status === 'PENDING_APPROVAL') { <button class="btn small ghost" [disabled]="loading()" (click)="cancel(r)">Cancel</button> }
                  @if (r.fdaId) { <a [routerLink]="['/fd', r.fdaId]" class="mono">{{ r.fdAcctNum }}</a> }
                </td>
              </tr>
            } @empty {
              <tr><td colspan="6" class="muted">No requests yet.</td></tr>
            }
          </tbody>
        </table>
      </div>
    }

    <div class="card">
      <form class="toolbar" (ngSubmit)="search()">
        <div class="field">
          <label for="acct">Account number</label>
          <input id="acct" name="acct" [(ngModel)]="query" placeholder="FD0010000056">
        </div>
        <button class="btn" type="submit" [disabled]="loading()">Search</button>
        <button class="btn ghost" type="button" (click)="clear()" [disabled]="loading()">Show all</button>
      </form>

      <table>
        <thead>
          <tr>
            <th>Account</th>
            <th>Customer</th>
            <th>Product</th>
            <th>Status</th>
            <th class="num">Balance</th>
            <th>Matures</th>
          </tr>
        </thead>
        <tbody>
          @for (row of rows(); track row.fdaId) {
            <tr>
              <td><a class="mono" [routerLink]="['/fd', row.fdaId]">{{ row.acctNum }}</a></td>
              <td>{{ row.custNameSnap }}</td>
              <td>{{ row.productCode }}</td>
              <td><span class="chip {{ row.status }}">{{ row.status }}</span></td>
              <td class="num">{{ row.principalBal | number:'1.2-2' }}</td>
              <td>{{ row.matDt | date:'d MMM y' }}</td>
            </tr>
          } @empty {
            @if (!loading()) { <tr><td colspan="6" class="muted">No fixed deposits found.</td></tr> }
          }
        </tbody>
      </table>

      <div class="pager">
        <span class="muted">Page {{ page() + 1 }} of {{ pages() }} · {{ total() }} in total</span>
        <button class="btn ghost small" [disabled]="loading() || page() === 0" (click)="go(-1)">Previous</button>
        <button class="btn ghost small" [disabled]="loading() || page() + 1 >= pages()" (click)="go(1)">Next</button>
      </div>
    </div>
  `
})
export class FdAccountsPage implements OnInit {
  private readonly fd = inject(FdApi);
  private readonly auth = inject(AuthService);

  protected readonly rows = signal<FdAccountSummary[]>([]);
  protected readonly total = signal(0);
  protected readonly page = signal(0);
  protected readonly loading = signal(false);
  protected readonly requests = signal<FdOpenRequest[]>([]);
  protected readonly waiting = signal(0);
  protected readonly error = signal('');
  protected query = '';

  protected readonly isStaff = computed(() => this.auth.role() !== 'CUSTOMER');
  protected readonly pages = computed(() => Math.max(1, Math.ceil(this.total() / PAGE_SIZE)));

  ngOnInit(): void {
    this.load();
    this.loadRequests();
  }

  protected cancel(r: FdOpenRequest): void {
    if (!confirm(inLanguage('Cancel this fixed deposit request?'))) { return; }
    this.loading.set(true);
    this.fd.cancelOpenRequest(r.requestId).subscribe({
      next: () => { this.loading.set(false); this.loadRequests(); },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }

  /** A customer's own requests; for staff, only how many are waiting. */
  private loadRequests(): void {
    this.fd.openRequests(this.isStaff() ? 'PENDING_APPROVAL' : undefined).subscribe({
      next: rows => { if (this.isStaff()) { this.waiting.set(rows.length); } else { this.requests.set(rows); } },
      error: () => undefined,
    });
  }

  protected search(): void { this.page.set(0); this.load(); }

  protected clear(): void { this.query = ''; this.search(); }

  protected go(step: number): void { this.page.update(p => p + step); this.load(); }

  private load(): void {
    this.loading.set(true);
    this.error.set('');
    this.fd.listAccounts(this.query.trim(), this.page(), PAGE_SIZE).subscribe({
      next: p => { this.rows.set(p.content); this.total.set(p.totalElements); this.loading.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); },
    });
  }
}
