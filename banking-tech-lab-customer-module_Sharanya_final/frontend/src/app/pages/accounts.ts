import { Component, inject, signal } from '@angular/core';
import { DatePipe, DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../core/api.service';
import { SavingsAccount, SavingsSummary, SavingsTransaction } from '../core/models';
import { MoneyPipe } from '../core/money';
import { errorMessage } from '../core/errors';
import { savingsStatusChip, savingsStatusText } from '../core/savings-status';

/** The customer's savings accounts: open one (up to the bank's limit), see balances, rates and transactions, ask to close one. */
@Component({
  selector: 'app-accounts',
  imports: [MoneyPipe, DecimalPipe, DatePipe, FormsModule],
  template: `
    <div class="spread">
      <div><h1>My accounts</h1>
        <p class="sub">Savings accounts are held in your country's currency. Interest is worked out daily and credited every quarter.</p></div>
      @if (summary(); as s) {
        <div style="text-align:right">
          <button class="btn" [disabled]="opening() || s.openAccounts >= s.maxAccounts" (click)="open()">
            {{ opening() ? 'Opening…' : 'Open a savings account' }}</button>
          <div class="hint">{{ s.openAccounts }} of {{ s.maxAccounts }} accounts
            @if (s.openAccounts >= s.maxAccounts) { · limit reached }</div>
        </div>
      }
    </div>
    @if (error()) { <div class="alert error">{{ error() }}</div> }
    @if (notice()) { <div class="alert info">{{ notice() }}</div> }

    @for (a of summary()?.accounts ?? []; track a.acctNum) {
      <div class="card">
        <div class="spread">
          <div>
            <h2 style="margin:0">Savings account <span class="mono">{{ a.acctNum }}</span></h2>
            <span class="muted">Opened {{ a.openDate | date:'d MMM y' }} · {{ a.currencyCode }}</span>
          </div>
          <span class="chip {{ chip(a.status) }}">{{ statusText(a.status) }}</span>
        </div>
        <div class="grid" style="margin:14px 0">
          <div><div class="muted">Balance</div><div class="big">{{ a.balance | money:a.currencyCode:a.currencyDecimals }}</div></div>
          <div><div class="muted">Interest rate</div><div class="big">{{ a.interestRate | number:'1.2-2' }}%</div>
            <div class="hint">Base {{ a.baseRate | number:'1.2-2' }}%{{ a.rateExtras ? ' + ' + extrasText(a.rateExtras) : '' }}</div></div>
          <div><div class="muted">Interest earned, not yet credited</div>{{ a.accruedInterest | money:a.currencyCode:a.currencyDecimals }}</div>
        </div>
        @if (a.status === 'PENDING_APPROVAL') {
          <div class="alert info">You can use this account once a bank officer approves it. If your KYC isn't verified yet, that happens first.</div>
        }
        @if (a.status === 'CLOSURE_REQUESTED') {
          <div class="alert info">You asked to close this account on {{ a.closeRequestedDate | date:'d MMM y' }}. A bank officer will
            credit the interest earned so far and pay out the balance. It keeps earning interest until then.</div>
        }
        @if (a.status === 'CLOSED') {
          <div class="alert info">Closed on {{ a.closedDate | date:'d MMM y' }}. It no longer counts toward your account limit.</div>
        }
        @if (a.status === 'ACTIVE' && a.closeDeclineReason) {
          <div class="alert error">The bank kept this account open: {{ a.closeDeclineReason }}</div>
        }
        @if (a.status === 'REJECTED') {
          <div class="alert error">The bank did not approve this account{{ a.rejectReason ? ': ' + a.rejectReason : '.' }}
            It doesn't count toward your account limit, so you can open another.</div>
        }
        <div class="row">
          <button class="btn ghost small" (click)="toggle(a)">{{ openTxns() === a.acctNum ? 'Hide' : 'Show' }} transactions</button>
          @if (a.status === 'ACTIVE' || a.status === 'PENDING_APPROVAL') {
            @if (closing() === a.acctNum) {
              <input placeholder="Reason (optional)" style="max-width:220px" [(ngModel)]="closeReason" [disabled]="busy()">
              <button class="btn small" [disabled]="busy()" (click)="requestClosure(a)">
                {{ a.status === 'ACTIVE' ? 'Ask to close' : 'Cancel this account' }}</button>
              <button class="btn ghost small" [disabled]="busy()" (click)="closing.set(null)">Keep it</button>
            } @else {
              <button class="btn ghost small" (click)="closing.set(a.acctNum); closeReason = ''">
                {{ a.status === 'ACTIVE' ? 'Close account' : 'Cancel request' }}</button>
            }
          }
        </div>
        @if (openTxns() === a.acctNum) {
          <table style="margin-top:12px">
            <thead><tr><th>Date</th><th>Details</th><th style="text-align:right">Amount</th><th style="text-align:right">Balance</th></tr></thead>
            <tbody>
              @for (t of txns(); track t.id) {
                <tr>
                  <td>{{ t.txnDate | date:'d MMM y' }}</td>
                  <td>{{ t.remarks || t.type }} @if (t.ref) { <span class="muted mono">{{ t.ref }}</span> }</td>
                  <td style="text-align:right" [style.color]="t.drCr === 'C' ? 'var(--ok, #18794e)' : 'var(--bad, #b42318)'">
                    {{ t.drCr === 'C' ? '+' : '−' }}{{ t.amount | money:t.currencyCode:a.currencyDecimals }}</td>
                  <td style="text-align:right">{{ t.balanceAfter | money:t.currencyCode:a.currencyDecimals }}</td>
                </tr>
              } @empty {
                <tr><td colspan="4" class="muted">No transactions yet.</td></tr>
              }
            </tbody>
          </table>
        }
      </div>
    } @empty {
      @if (summary()) { <div class="card muted">You don't have a savings account yet. Open one to receive fixed deposit payouts.</div> }
    }
  `
})
export class AccountsPage {
  private readonly api = inject(ApiService);
  protected readonly summary = signal<SavingsSummary | null>(null);
  protected readonly txns = signal<SavingsTransaction[]>([]);
  protected readonly openTxns = signal<string | null>(null);
  protected readonly opening = signal(false);
  /** The account whose close/cancel form is open. */
  protected readonly closing = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected closeReason = '';
  protected readonly error = signal('');
  protected readonly notice = signal('');

  constructor() { this.load(); }

  protected open(): void {
    this.opening.set(true);
    this.error.set('');
    this.api.openSavings().subscribe({
      next: a => {
        this.notice.set(`Savings account ${a.acctNum} requested at ${a.interestRate}% a year. A bank officer will review and approve it.`);
        this.opening.set(false);
        this.load();
      },
      error: e => { this.error.set(errorMessage(e)); this.opening.set(false); }
    });
  }

  /** An active account waits for a bank officer; one still waiting for approval is cancelled at once. */
  protected requestClosure(a: SavingsAccount): void {
    this.busy.set(true);
    this.error.set('');
    this.api.requestClosure(a.acctNum, this.closeReason.trim()).subscribe({
      next: r => {
        this.notice.set(r.status === 'CLOSED' ? `Account ${r.acctNum} cancelled.`
          : `Request to close ${r.acctNum} sent. A bank officer will pay out the balance with the interest earned so far.`);
        this.closing.set(null);
        this.busy.set(false);
        this.load();
      },
      error: e => { this.error.set(errorMessage(e)); this.busy.set(false); }
    });
  }

  protected toggle(a: SavingsAccount): void {
    if (this.openTxns() === a.acctNum) { this.openTxns.set(null); return; }
    this.openTxns.set(a.acctNum);
    this.txns.set([]);
    this.api.savingsTransactions(a.acctNum).subscribe({ next: t => this.txns.set(t), error: e => this.error.set(errorMessage(e)) });
  }

  protected readonly statusText = savingsStatusText;
  protected readonly chip = savingsStatusChip;

  /** "SENIOR_CITIZEN +0.5, WOMEN +0.25" -> "Senior citizen +0.5%, Women +0.25%" */
  protected extrasText(extras: string): string {
    return extras.split(', ').map(x => {
      const [code, rate] = x.split(' ');
      return code.charAt(0) + code.slice(1).toLowerCase().replace(/_/g, ' ') + ' ' + rate + '%';
    }).join(', ');
  }

  private load(): void {
    this.api.savings().subscribe({ next: s => this.summary.set(s), error: e => this.error.set(errorMessage(e)) });
  }
}
