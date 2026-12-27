import { Component, ElementRef, OnDestroy, inject, signal, viewChild } from '@angular/core';
import { Observable } from 'rxjs';
import { ApiService } from '../core/api.service';
import { errorMessage } from '../core/errors';

/** What one confirmed change needs: whose details, the new email when the change sets one, and the save call. */
export interface ChangeRequest {
  custId: string;
  newEmail: string | null;
  save: (changeToken: string) => Observable<unknown>;
}

const RESEND_WAIT_SECONDS = 60;

/**
 * The "enter the OTP" popup for changing a customer's names, contacts, addresses or KYC documents. It emails a code
 * (to the new address when the change sets a new email), checks it, then runs the save with the change token.
 * Registration does not use it. A token whose save failed (e.g. a duplicate value) is kept, so retrying the same
 * kind of change within its lifetime does not ask for another code.
 */
@Component({
  selector: 'app-change-otp-dialog',
  template: `
    <dialog #dialog class="otp-dialog" aria-labelledby="otp-title" (cancel)="onEscape($event)">
      <form (submit)="$event.preventDefault(); verify()">
        <h2 id="otp-title">Confirm this change</h2>
        @if (sending()) {
          <p class="sub">Sending a code…</p>
        } @else if (sentTo()) {
          <p class="sub">Enter the 6-digit code sent to <b>{{ sentTo() }}</b>{{ newEmail() ? ' (the new address)' : '' }}.
            It expires in 10 minutes.</p>
        }
        @if (error()) { <div class="alert error" role="alert">{{ error() }}</div> }
        <div class="field">
          <label for="change-otp-code">One-time code</label>
          <input #codeInput id="change-otp-code" class="otp-input" type="text" inputmode="numeric" autocomplete="one-time-code"
            maxlength="6" placeholder="000000" [value]="code()" (input)="onCode($any($event.target).value)" [disabled]="!sentTo()">
        </div>
        <div class="row otp-actions">
          <button type="button" class="btn link" [disabled]="busy() || sending() || resendIn() > 0" (click)="send()">
            {{ resendIn() > 0 ? 'Resend in ' + resendIn() + 's' : 'Resend code' }}</button>
          <span class="otp-spacer"></span>
          <button type="button" class="btn ghost" [disabled]="busy()" (click)="cancel()">Cancel</button>
          <button type="submit" class="btn" [disabled]="code().length !== 6 || busy() || !sentTo()">
            {{ busy() ? 'Checking…' : 'Verify & save' }}</button>
        </div>
      </form>
    </dialog>
  `
})
export class ChangeOtpDialog implements OnDestroy {
  private readonly api = inject(ApiService);
  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  private readonly codeInput = viewChild<ElementRef<HTMLInputElement>>('codeInput');

  protected readonly code = signal('');
  protected readonly sentTo = signal('');
  protected readonly newEmail = signal<string | null>(null);
  protected readonly error = signal('');
  protected readonly sending = signal(false);
  protected readonly busy = signal(false);
  protected readonly resendIn = signal(0);

  private request: ChangeRequest | null = null;
  private settle: { resolve: (saved: boolean) => void; reject: (err: unknown) => void } | null = null;
  private timer: ReturnType<typeof setInterval> | undefined;
  /** A verified token whose save failed, reusable for the same customer and email target until it expires. */
  private unused: { key: string; token: string; expiresAt: number } | null = null;

  /**
   * Confirms and saves one change. Resolves true once saved, false if cancelled; rejects with the HTTP error if
   * the save itself fails, so the page can show it. The popup is closed before the promise settles.
   */
  confirm(request: ChangeRequest): Promise<boolean> {
    const key = keyOf(request);
    if (this.unused && this.unused.key === key && this.unused.expiresAt > Date.now()) {
      return this.runSave(request, this.unused.token);
    }
    this.request = request;
    this.newEmail.set(request.newEmail);
    this.code.set('');
    this.error.set('');
    this.sentTo.set('');
    this.dialog().nativeElement.showModal();
    this.send();
    return new Promise<boolean>((resolve, reject) => (this.settle = { resolve, reject }));
  }

  protected send(): void {
    if (!this.request) { return; }
    this.sending.set(true);
    this.error.set('');
    this.api.sendChangeOtp(this.request.custId, this.request.newEmail).subscribe({
      next: r => {
        this.sentTo.set(r.sentTo);
        this.sending.set(false);
        this.code.set('');
        this.startResendTimer();
        setTimeout(() => this.codeInput()?.nativeElement.focus());
      },
      error: e => { this.error.set(errorMessage(e)); this.sending.set(false); }
    });
  }

  protected onCode(value: string): void {
    this.code.set(value.replace(/\D/g, '').slice(0, 6));
    this.error.set('');
  }

  protected verify(): void {
    const request = this.request;
    if (!request || this.code().length !== 6 || this.busy()) { return; }
    this.busy.set(true);
    this.error.set('');
    this.api.verifyChangeOtp(request.custId, this.code()).subscribe({
      next: r => {
        const token = r.changeToken ?? '';
        // the server keeps a token unused until a save succeeds; its lifetime is under the OTP's 10 minutes
        this.unused = { key: keyOf(request), token, expiresAt: Date.now() + 9 * 60_000 };
        const settle = this.settle;
        this.settle = null;
        this.hide();
        this.runSave(request, token).then(saved => settle?.resolve(saved), err => settle?.reject(err));
      },
      error: e => { this.error.set(errorMessage(e)); this.busy.set(false); this.code.set(''); }
    });
  }

  private runSave(request: ChangeRequest, token: string): Promise<boolean> {
    return new Promise<boolean>((resolve, reject) => {
      request.save(token).subscribe({
        next: () => { this.unused = null; resolve(true); },
        error: e => {
          // a refused token cannot be reused; any other failure leaves it unused on the server
          if (e?.error?.code === 'CHANGE_OTP_REQUIRED') { this.unused = null; }
          reject(e);
        }
      });
    });
  }

  protected onEscape(event: Event): void {
    event.preventDefault();
    if (!this.busy()) { this.cancel(); }
  }

  protected cancel(): void {
    this.hide();
    this.settle?.resolve(false);
    this.settle = null;
  }

  private hide(): void {
    clearInterval(this.timer);
    this.resendIn.set(0);
    this.busy.set(false);
    this.request = null;
    this.dialog().nativeElement.close();
  }

  private startResendTimer(): void {
    clearInterval(this.timer);
    this.resendIn.set(RESEND_WAIT_SECONDS);
    this.timer = setInterval(() => {
      this.resendIn.update(s => Math.max(0, s - 1));
      if (this.resendIn() === 0) { clearInterval(this.timer); }
    }, 1000);
  }

  ngOnDestroy(): void { clearInterval(this.timer); }
}

function keyOf(r: ChangeRequest): string {
  return r.custId + '|' + (r.newEmail ?? '').trim().toLowerCase();
}
