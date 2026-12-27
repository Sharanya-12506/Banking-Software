import { Component, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../core/api.service';
import { SavingsAccount } from '../core/models';
import { errorMessage } from '../core/errors';

/** Approve / reject buttons for a savings account waiting for a bank officer or admin. */
@Component({
  selector: 'app-approval-actions',
  imports: [FormsModule],
  template: `
    <div class="row">
      <button class="btn small" [disabled]="busy()" (click)="approve()">Approve</button>
      <input placeholder="Reason, to reject" style="max-width:200px" [(ngModel)]="reason" [disabled]="busy()" [class.invalid]="reasonMissing">
      <button class="btn ghost small" [disabled]="busy()" (click)="reject()">Reject</button>
      @if (reasonMissing) { <div class="err-text">Enter the reason for rejecting</div> }
    </div>
    @if (error()) { <div class="hint" style="color:var(--bad)">{{ error() }}</div> }
  `
})
export class ApprovalActions {
  private readonly api = inject(ApiService);
  readonly account = input.required<SavingsAccount>();
  /** Emits the account after the officer's decision, so the parent can reload. */
  readonly decided = output<SavingsAccount>();
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected reason = '';

  protected approve(): void {
    this.run(this.api.approveSavings(this.account().acctNum));
  }

  protected reasonMissing = false;

  protected reject(): void {
    this.reasonMissing = !this.reason.trim();
    if (this.reasonMissing) { return; }
    this.run(this.api.rejectSavings(this.account().acctNum, this.reason.trim()));
  }

  private run(call: ReturnType<ApiService['approveSavings']>): void {
    this.busy.set(true);
    this.error.set('');
    call.subscribe({
      next: a => { this.busy.set(false); this.reason = ''; this.decided.emit(a); },
      error: e => { this.error.set(errorMessage(e)); this.busy.set(false); }
    });
  }
}
