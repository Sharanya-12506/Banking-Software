import { Component, effect, inject, input, signal } from '@angular/core';
import { DecimalPipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../core/api.service';
import { SavingsAccount, SavingsSummary } from '../core/models';
import { MoneyPipe } from '../core/money';
import { errorMessage } from '../core/errors';
import { savingsStatusChip, savingsStatusText } from '../core/savings-status';
import { ApprovalActions } from './approval-actions';
import { ClosureActions } from './closure-actions';

/** Staff view of a customer's savings accounts: approve new ones, take cash deposits, close them (bank officer / admin). */
@Component({
  selector: 'app-savings-panel',
  imports: [FormsModule, MoneyPipe, DecimalPipe, ApprovalActions, ClosureActions],
  template: `
    <div class="card">
      <h2>Savings accounts</h2>
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      @if (message()) { <div class="alert ok">{{ message() }}</div> }
      @if (summary(); as s) {
        <p class="muted">{{ s.openAccounts }} of {{ s.maxAccounts }} accounts. Customers open their own accounts from the portal.</p>
        <table>
          <thead><tr><th>Account</th><th>Status</th><th>Rate</th><th style="text-align:right">Balance</th><th>Action</th></tr></thead>
          <tbody>
            @for (a of s.accounts; track a.acctNum) {
              <tr>
                <td class="mono">{{ a.acctNum }}</td>
                <td><span class="chip {{ chip(a.status) }}">{{ statusText(a.status) }}</span>
                  @if (a.status === 'CLOSED') { <div class="hint">by {{ a.closedBy }} on {{ a.closedDate }}</div> }
                  @else if (a.decidedBy) { <div class="hint">by {{ a.decidedBy }}{{ a.rejectReason ? ': ' + a.rejectReason : '' }}</div> }</td>
                <td>{{ a.interestRate | number:'1.2-2' }}%</td>
                <td style="text-align:right">{{ a.balance | money:a.currencyCode:a.currencyDecimals }}</td>
                <td>
                  @if (a.status === 'PENDING_APPROVAL') {
                    <app-approval-actions [account]="a" (decided)="onDecided($event)" />
                  } @else if (a.status === 'CLOSURE_REQUESTED') {
                    <app-closure-actions [account]="a" (decided)="onClosure($event)" />
                  } @else if (a.status === 'ACTIVE') {
                    <div class="row">
                      <input type="number" min="0" [step]="step(a)" style="max-width:150px" [placeholder]="a.currencyCode"
                             [(ngModel)]="amounts[a.acctNum]" [class.invalid]="!!depositError[a.acctNum]">
                      <button class="btn small" [disabled]="busy()" (click)="deposit(a)">Deposit</button>
                      @if (depositError[a.acctNum]; as m) { <div class="err-text">{{ m }}</div> }
                    </div>
                  }
                </td>
              </tr>
            } @empty {
              <tr><td colspan="5" class="muted">No savings accounts.</td></tr>
            }
          </tbody>
        </table>
      }
    </div>
  `
})
export class SavingsPanel {
  private readonly api = inject(ApiService);
  readonly custId = input.required<string>();
  protected readonly summary = signal<SavingsSummary | null>(null);
  protected readonly error = signal('');
  protected readonly message = signal('');
  protected readonly busy = signal(false);
  protected amounts: Record<string, number | null> = {};

  protected readonly statusText = savingsStatusText;
  protected readonly chip = savingsStatusChip;

  constructor() { effect(() => this.load(this.custId())); }

  protected onDecided(a: SavingsAccount): void {
    this.error.set('');
    this.message.set(`${a.acctNum} ${a.status === 'ACTIVE' ? 'approved' : 'rejected'}.`);
    this.load(this.custId());
  }

  protected onClosure(a: SavingsAccount): void {
    this.error.set('');
    this.message.set(`${a.acctNum} ${a.status === 'CLOSED' ? 'closed' : 'kept open'}.`);
    this.load(this.custId());
  }

  /** Input step matching the currency's minor unit: 1 for JPY, 0.01 for INR, 0.001 for KWD. */
  protected step(a: SavingsAccount): string { return a.currencyDecimals === 0 ? '1' : (1 / 10 ** a.currencyDecimals).toFixed(a.currencyDecimals); }

  /** Messages under a deposit box, by account number. */
  protected readonly depositError: Record<string, string> = {};

  protected deposit(a: SavingsAccount): void {
    const amount = this.amounts[a.acctNum];
    if (!amount || Number(amount) <= 0) {
      this.depositError[a.acctNum] = "Enter the amount to deposit";
      return;
    }
    this.depositError[a.acctNum] = "";
    this.busy.set(true);
    this.error.set('');
    this.message.set('');
    this.api.deposit(a.acctNum, amount, 'Cash deposit at branch').subscribe({
      next: r => {
        this.message.set(`Deposited into ${r.acctNum}. New balance shown below.`);
        this.amounts[a.acctNum] = null;
        this.busy.set(false);
        this.load(this.custId());
      },
      error: e => { this.error.set(errorMessage(e)); this.busy.set(false); }
    });
  }

  private load(custId: string): void {
    this.api.savings(custId).subscribe({ next: s => this.summary.set(s), error: e => this.error.set(errorMessage(e)) });
  }
}
