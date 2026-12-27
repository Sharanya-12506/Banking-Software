import { inLanguage } from '../core/i18n';
import { Component, OnInit, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../core/api.service';
import { SavingsAccount } from '../core/models';
import { MoneyPipe } from '../core/money';
import { errorMessage } from '../core/errors';

/**
 * Close / decline for an account whose holder asked to close it (bank officer / admin). Interest to date is
 * credited on closing; the rest is paid out in cash or moved to another of the customer's active accounts
 * in the same currency.
 */
@Component({
  selector: 'app-closure-actions',
  imports: [FormsModule, MoneyPipe],
  template: `
    <div class="row">
      <select [(ngModel)]="payout" [disabled]="busy()" style="max-width:220px">
        <option value="CASH">Pay out in cash</option>
        <option value="TRANSFER" [disabled]="!targets().length">Move to another account</option>
      </select>
      @if (payout === 'TRANSFER') {
        <select [(ngModel)]="transferTo" [disabled]="busy()" style="max-width:220px">
          @for (t of targets(); track t.acctNum) {
            <option [value]="t.acctNum">{{ t.acctNum }} ({{ t.balance | money:t.currencyCode:t.currencyDecimals }})</option>
          }
        </select>
      }
      <button class="btn small" [disabled]="busy()" (click)="close()">Close account</button>
      @if (transferMissing) { <div class="err-text">Choose the account to move the balance to</div> }
    </div>
    <div class="row" style="margin-top:6px">
      <input placeholder="Reason, to decline" style="max-width:220px" [(ngModel)]="reason" [disabled]="busy()" [class.invalid]="reasonMissing">
      <button class="btn ghost small" [disabled]="busy()" (click)="decline()">Decline</button>
      @if (reasonMissing) { <div class="err-text">Enter the reason for declining</div> }
    </div>
    @if (account().closeRequestReason) { <div class="hint">Customer's reason: {{ account().closeRequestReason }}</div> }
    @if (error()) { <div class="hint" style="color:var(--bad)">{{ error() }}</div> }
  `
})
export class ClosureActions implements OnInit {
  private readonly api = inject(ApiService);
  readonly account = input.required<SavingsAccount>();
  /** Emits the account after the officer's decision, so the parent can reload. */
  readonly decided = output<SavingsAccount>();
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  /** The customer's other active accounts in the same currency: where the balance can go. */
  protected readonly targets = signal<SavingsAccount[]>([]);
  protected payout: 'CASH' | 'TRANSFER' = 'CASH';
  protected transferTo = '';
  protected reason = '';

  ngOnInit(): void {
    const a = this.account();
    this.api.savings(a.custId).subscribe({
      next: s => {
        this.targets.set(s.accounts.filter(t => t.acctNum !== a.acctNum && t.status === 'ACTIVE' && t.currencyCode === a.currencyCode));
        this.transferTo = this.targets()[0]?.acctNum ?? '';
      },
      error: () => this.targets.set([])
    });
  }

  protected transferMissing = false;
  protected reasonMissing = false;

  protected close(): void {
    this.transferMissing = this.payout === 'TRANSFER' && !this.transferTo;
    if (this.transferMissing) { return; }
    const a = this.account();
    const where = this.payout === 'CASH' ? 'paid out in cash' : `moved to ${this.transferTo}`;
    if (!confirm(inLanguage(`Close ${a.acctNum}? Interest to date is credited and the balance ${where}. This can't be undone.`))) { return; }
    this.run(this.api.closeSavings(a.acctNum, this.payout, this.payout === 'TRANSFER' ? this.transferTo : null));
  }

  protected decline(): void {
    this.reasonMissing = !this.reason.trim();
    if (this.reasonMissing) { return; }
    this.run(this.api.declineClosure(this.account().acctNum, this.reason.trim()));
  }

  private run(call: ReturnType<ApiService['closeSavings']>): void {
    this.busy.set(true);
    this.error.set('');
    call.subscribe({
      next: a => { this.busy.set(false); this.reason = ''; this.decided.emit(a); },
      error: e => { this.error.set(errorMessage(e)); this.busy.set(false); }
    });
  }
}
