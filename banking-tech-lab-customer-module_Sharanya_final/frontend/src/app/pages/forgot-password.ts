import { Component, inject, signal, viewChild } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { FieldErrorComponent, errorShown, revealErrors } from '../core/field-error';
import { OtpCodeInput, otpErrorMessage } from '../components/otp-code-input';
import { PasswordToggle } from '../components/password-toggle';

function matches(group: AbstractControl): ValidationErrors | null {
  return group.get('password')?.value === group.get('confirm')?.value ? null : { mismatch: true };
}

/**
 * Forgot password: email, then the emailed 6-digit code, then a new password (same rules as registration). The
 * first answer never says whether an account exists. After the reset the person signs in again; it never signs
 * them in by itself.
 */
@Component({
  selector: 'app-forgot-password',
  imports: [ReactiveFormsModule, RouterLink, FieldErrorComponent, OtpCodeInput, PasswordToggle],
  template: `
    <div class="card narrow">
      <h1>Reset your password</h1>
      @if (error()) { <div class="alert error" role="alert">{{ error() }}</div> }

      @switch (step()) {
        @case ('email') {
          <p class="sub">Enter the email address of your account. We'll send you a code to choose a new password.</p>
          <form [formGroup]="emailForm" (ngSubmit)="send()" novalidate>
            <div class="field"><label for="reset-email">Email</label>
              <input id="reset-email" type="email" formControlName="email" autocomplete="email" [class.invalid]="emailShown()">
              <app-field-error [control]="emailForm.controls.email" [messages]="{ required: 'Email is required', email: 'Enter a valid email address, such as name@example.com' }" /></div>
            <button class="btn" [disabled]="loading()">{{ loading() ? 'Sending…' : 'Send code' }}</button>
          </form>
        }
        @case ('code') {
          <div class="alert ok" role="status">If an account exists for this email, we've sent a code</div>
          <app-otp-code-input #otp [email]="email()" [error]="otpError()" [disabled]="loading()"
            (complete)="verify($event)" (resend)="resend()" />
          <p class="hint"><button type="button" class="btn link" (click)="startOver()">Use a different email</button></p>
        }
        @case ('password') {
          <p class="sub">Choose a new password.</p>
          <form [formGroup]="passwordForm" (ngSubmit)="save()" novalidate>
            <div class="field"><label for="reset-password">New password</label>
              <app-password-toggle inputId="reset-password" [control]="passwordForm.controls.password" autocomplete="new-password"
                [invalid]="passwordShown()" />
              <div class="hint">At least 8 characters</div>
              <app-field-error [control]="passwordForm.controls.password" [messages]="{ required: 'Enter a password', minlength: 'At least 8 characters', maxlength: 'Use at most 100 characters' }" /></div>
            <div class="field"><label for="reset-confirm">Confirm password</label>
              <app-password-toggle inputId="reset-confirm" [control]="passwordForm.controls.confirm" autocomplete="new-password"
                label="confirm password" [invalid]="mismatchShown()" />
              <app-field-error [control]="passwordForm.controls.confirm" [messages]="{ required: 'Please confirm your password' }" />
              @if (mismatchShown()) { <div class="err-text" role="alert">Passwords do not match</div> }</div>
            <button class="btn" [disabled]="loading()">{{ loading() ? 'Saving…' : 'Change password' }}</button>
          </form>
        }
      }
      <p class="hint" style="margin-top:14px"><a routerLink="/login">Back to sign in</a></p>
    </div>`
})
export class ForgotPasswordPage {
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly otp = viewChild<OtpCodeInput>('otp');
  protected readonly step = signal<'email' | 'code' | 'password'>('email');
  protected readonly email = signal('');
  protected readonly loading = signal(false);
  protected readonly error = signal('');
  protected readonly otpError = signal('');
  private resetToken = '';
  protected readonly emailForm = this.fb.nonNullable.group({ email: ['', [Validators.required, Validators.email]] });
  protected readonly passwordForm = this.fb.nonNullable.group({
    password: ['', [Validators.required, Validators.minLength(8), Validators.maxLength(100)]],
    confirm: ['', Validators.required]
  }, { validators: matches });

  protected emailShown(): boolean { return errorShown(this.emailForm.controls.email); }
  protected passwordShown(): boolean { return errorShown(this.passwordForm.controls.password); }
  protected mismatchShown(): boolean {
    const c = this.passwordForm.controls.confirm;
    return this.passwordForm.hasError('mismatch') && !!c.value && c.touched && c.dirty;
  }

  protected send(): void {
    if (this.emailForm.invalid) { revealErrors(this.emailForm); return; }
    this.request(this.emailForm.controls.email.value.trim(), () => this.step.set('code'));
  }

  protected resend(): void {
    this.request(this.email(), () => this.otp()?.restart());
  }

  private request(email: string, then: () => void): void {
    this.loading.set(true);
    this.error.set('');
    this.otpError.set('');
    this.auth.sendPasswordResetCode(email).subscribe({
      next: () => { this.email.set(email); this.loading.set(false); then(); },
      error: e => { (this.step() === 'code' ? this.otpError : this.error).set(otpErrorMessage(e)); this.loading.set(false); }
    });
  }

  protected verify(code: string): void {
    this.loading.set(true);
    this.otpError.set('');
    this.auth.verifyPasswordResetCode(this.email(), code).subscribe({
      next: r => { this.resetToken = r.resetToken; this.loading.set(false); this.step.set('password'); },
      error: e => { this.otpError.set(otpErrorMessage(e)); this.loading.set(false); this.otp()?.clear(); }
    });
  }

  protected save(): void {
    if (this.passwordForm.invalid) { revealErrors(this.passwordForm); return; }
    this.loading.set(true);
    this.error.set('');
    this.auth.resetPassword(this.email(), this.resetToken, this.passwordForm.controls.password.value).subscribe({
      next: () => void this.router.navigate(['/login'], { queryParams: { reset: 1 } }),
      error: e => {
        this.loading.set(false);
        // the reset session expired: start again from the code
        this.error.set(otpErrorMessage(e));
        if ((e as { error?: { code?: string } })?.error?.code === 'OTP_EXPIRED') this.step.set('email');
      }
    });
  }

  protected startOver(): void {
    this.step.set('email');
    this.otpError.set('');
    this.error.set('');
  }
}
