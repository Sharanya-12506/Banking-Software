import { Component, ElementRef, OnDestroy, input, output, signal, viewChildren } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { errorMessage } from '../core/errors';

const RESEND_WAIT_SECONDS = 60;
const LENGTH = 6;

/** a***@gmail.com: the first letter and the domain of an email address. */
export function maskEmail(email: string): string {
  const at = email.indexOf('@');
  return at <= 0 ? email : email.charAt(0) + '***' + email.slice(at);
}

/** The message for a refused email code: wrong, expired and too many attempts each read differently. */
export function otpErrorMessage(err: unknown): string {
  const code = err instanceof HttpErrorResponse ? err.error?.code : null;
  switch (code) {
    case 'OTP_INVALID': return 'That code is not correct. Check the email and try again.';
    case 'OTP_EXPIRED': return 'This code has expired. Request a new code.';
    case 'OTP_TOO_MANY_ATTEMPTS': return 'Too many incorrect codes. Request a new code.';
    default: return errorMessage(err);
  }
}

/**
 * The "enter the code we emailed you" step, shared by registration and forgot password: six digit boxes (typing
 * moves forward, backspace moves back, pasting the whole code fills every box, phones open the number keypad), where
 * the code was sent (partly hidden), and a "Resend code" button with a visible countdown. Errors are announced to
 * screen readers. Emits the code once all six digits are in, and resend when asked.
 */
@Component({
  selector: 'app-otp-code-input',
  template: `
    <div class="otp-step">
      <!-- one sentence (one text node) so it translates as a whole; the address fills the glossary's {0} -->
      <p class="sub" id="otp-sent-to">{{ 'We sent a 6-digit code to ' + masked() + '. It expires in 10 minutes.' }}</p>
      <fieldset class="otp-boxes" aria-describedby="otp-sent-to">
        <legend class="sr-only">Enter the 6-digit code</legend>
        @for (i of slots; track i) {
          <input #box class="otp-box" type="text" inputmode="numeric" autocomplete="one-time-code" maxlength="1"
            [attr.aria-label]="'Digit ' + (i + 1) + ' of 6'" [value]="digits()[i]" [disabled]="disabled()"
            [class.invalid]="!!error()" [attr.aria-invalid]="!!error()"
            (input)="onInput(i, $event)" (keydown)="onKey(i, $event)" (paste)="onPaste(i, $event)" (focus)="select($event)">
        }
      </fieldset>
      <div aria-live="assertive" class="otp-error">@if (error()) { <div class="err-text" role="alert">{{ error() }}</div> }</div>
      <div class="row otp-actions">
        <button type="button" class="btn link" [disabled]="disabled() || resendIn() > 0" (click)="askResend()">
          @if (resendIn() > 0) { Resend code in {{ resendIn() }}s } @else { Resend code }
        </button>
      </div>
    </div>
  `
})
export class OtpCodeInput implements OnDestroy {
  /** Where the code went (shown partly hidden). */
  readonly email = input.required<string>();
  readonly error = input<string>('');
  readonly disabled = input(false);
  readonly complete = output<string>();
  readonly resend = output<void>();

  protected readonly slots = Array.from({ length: LENGTH }, (_, i) => i);
  protected readonly digits = signal<string[]>(Array(LENGTH).fill(''));
  protected readonly resendIn = signal(RESEND_WAIT_SECONDS);
  private readonly boxes = viewChildren<ElementRef<HTMLInputElement>>('box');
  private timer: ReturnType<typeof setInterval> | undefined;

  constructor() {
    this.startCountdown();
    setTimeout(() => this.focus(0));
  }

  protected masked(): string { return maskEmail(this.email()); }

  /** Call when a code was refused: clears the boxes and goes back to the first, so the next try starts clean. */
  clear(): void {
    this.digits.set(Array(LENGTH).fill(''));
    setTimeout(() => this.focus(0));
  }

  /** Call after a new code was sent: clears the boxes and restarts the countdown. */
  restart(): void {
    this.digits.set(Array(LENGTH).fill(''));
    this.startCountdown();
    setTimeout(() => this.focus(0));
  }

  protected onInput(i: number, event: Event): void {
    const el = event.target as HTMLInputElement;
    const typed = el.value.replace(/\D/g, '');
    if (typed.length > 1) { this.fillFrom(i, typed); return; } // some keyboards insert the whole code into one box
    this.setDigit(i, typed);
    el.value = typed;
    if (typed && i < LENGTH - 1) this.focus(i + 1);
    this.emitIfComplete();
  }

  protected onKey(i: number, event: KeyboardEvent): void {
    if (event.key === 'Backspace' && !this.digits()[i] && i > 0) {
      event.preventDefault();
      this.setDigit(i - 1, '');
      this.focus(i - 1);
    } else if (event.key === 'ArrowLeft' && i > 0) {
      event.preventDefault();
      this.focus(i - 1);
    } else if (event.key === 'ArrowRight' && i < LENGTH - 1) {
      event.preventDefault();
      this.focus(i + 1);
    }
  }

  protected onPaste(i: number, event: ClipboardEvent): void {
    const text = (event.clipboardData?.getData('text') ?? '').replace(/\D/g, '');
    if (!text) return;
    event.preventDefault();
    this.fillFrom(text.length >= LENGTH ? 0 : i, text);
  }

  protected select(event: FocusEvent): void { (event.target as HTMLInputElement).select(); }

  protected askResend(): void { this.resend.emit(); }

  private fillFrom(start: number, text: string): void {
    const next = [...this.digits()];
    for (let k = 0; k < text.length && start + k < LENGTH; k++) next[start + k] = text[k];
    this.digits.set(next);
    this.focus(Math.min(start + text.length, LENGTH - 1));
    this.emitIfComplete();
  }

  private setDigit(i: number, value: string): void {
    const next = [...this.digits()];
    next[i] = value.slice(-1);
    this.digits.set(next);
  }

  private emitIfComplete(): void {
    const code = this.digits().join('');
    if (code.length === LENGTH) this.complete.emit(code);
  }

  private focus(i: number): void { this.boxes()[i]?.nativeElement.focus(); }

  private startCountdown(): void {
    clearInterval(this.timer);
    this.resendIn.set(RESEND_WAIT_SECONDS);
    this.timer = setInterval(() => {
      this.resendIn.update(s => Math.max(0, s - 1));
      if (this.resendIn() === 0) clearInterval(this.timer);
    }, 1000);
  }

  ngOnDestroy(): void { clearInterval(this.timer); }
}
