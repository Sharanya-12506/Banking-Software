import { Component, inject, signal, viewChild } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { errorMessage } from '../core/errors';
import { FieldErrorComponent, errorShown, revealErrors } from '../core/field-error';
import { OtpCodeInput, otpErrorMessage } from '../components/otp-code-input';
import { PasswordToggle } from '../components/password-toggle';

function matches(group: AbstractControl): ValidationErrors | null {
  return group.get('password')?.value === group.get('confirm')?.value ? null : { mismatch: true };
}

/** Usernames that look like a customer ID (CUST00000001) can't be registered, so sign-in is never ambiguous. */
export function notCustomerId(control: AbstractControl): ValidationErrors | null {
  return /^\s*CUST\d+\s*$/i.test(String(control.value ?? '')) ? { customerId: true } : null;
}

/** Letters, numbers, dots, underscores and hyphens (the spaces around the name are ignored). */
export const USERNAME_PATTERN = /^\s*[A-Za-z0-9._-]+\s*$/;

@Component({
  selector: 'app-register',
  imports: [ReactiveFormsModule, RouterLink, FieldErrorComponent, OtpCodeInput, PasswordToggle],
  template: `
    <div class="card narrow">
      <h1>Create your account</h1>
      <div class="row" style="margin-bottom:10px">
        <button type="button" class="btn small" [class.ghost]="bankCustomer()" (click)="setBankCustomer(false)">I'm a new customer</button>
        <button type="button" class="btn small" [class.ghost]="!bankCustomer()" (click)="setBankCustomer(true)">The bank gave me a customer ID</button>
      </div>
      <p class="sub">{{ bankCustomer()
        ? 'Use the email address and phone number the bank has on record for you. The email code expires in 10 minutes. After registering, you link your customer ID.'
        : 'After registering you fill in your KYC; a bank officer verifies it. The email code expires in 10 minutes.' }}</p>
      @if (error()) { <div class="alert error" role="alert">{{ error() }}</div> }
      <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
        <div class="field"><label for="reg-username">Username</label>
          <input id="reg-username" formControlName="username" autocomplete="username" aria-describedby="reg-username-rules"
            [class.invalid]="shown('username')">
          <div class="hint" id="reg-username-rules">3 to 50 characters: letters, numbers, dots, underscores and hyphens. Not case sensitive.</div>
          <app-field-error [control]="form.controls.username" [messages]="{
            required: 'Enter a username',
            minlength: 'Username must be between 3 and 50 characters',
            maxlength: 'Username must be between 3 and 50 characters',
            pattern: 'Use only letters, numbers, dots, underscores and hyphens',
            customerId: 'A username cannot look like a customer ID (CUST followed by numbers). Choose another username' }" /></div>
        <div class="field"><label for="reg-phone">Phone number</label>
          <input id="reg-phone" type="tel" formControlName="phone" autocomplete="tel" inputmode="tel" [class.invalid]="shown('phone')">
          <app-field-error [control]="form.controls.phone" [messages]="{ required: 'Phone number is required', pattern: 'Enter 10 to 15 digits, with an optional leading +' }" /></div>
        <div class="field"><label for="reg-email">Email</label>
          <input id="reg-email" type="email" formControlName="email" autocomplete="email" [class.invalid]="shown('email')" (input)="emailChanged()">
          <app-field-error [control]="form.controls.email" [messages]="{ required: 'Email is required', email: 'Enter a valid email address, such as name@example.com' }" />
          @if (!emailCodeSent() && !emailVerified()) {
            <button class="btn secondary" type="button" [disabled]="loading()" (click)="sendOtp()">Send OTP</button>
          }
          @if (emailCodeSent() && !emailVerified()) {
            <app-otp-code-input #otp [email]="form.controls.email.value" [error]="otpError()" [disabled]="loading()"
              (complete)="verifyCode($event)" (resend)="sendOtp()" />
          }
          @if (emailVerified()) { <div class="hint" role="status">Email verified. You can register now.</div> }
          </div>
        <div class="field"><label for="reg-password">Password</label>
          <app-password-toggle inputId="reg-password" [control]="form.controls.password" autocomplete="new-password"
            [invalid]="shown('password')" />
          <div class="hint">At least 8 characters</div>
          <app-field-error [control]="form.controls.password" [messages]="{ required: 'Enter a password', minlength: 'At least 8 characters', maxlength: 'Use at most 100 characters' }" /></div>
        <div class="field"><label for="reg-confirm">Confirm password</label>
          <app-password-toggle inputId="reg-confirm" [control]="form.controls.confirm" autocomplete="new-password" label="confirm password"
            [invalid]="mismatchShown()" />
          <app-field-error [control]="form.controls.confirm" [messages]="{ required: 'Please confirm your password' }" />
          @if (mismatchShown()) { <div class="err-text" role="alert">Passwords do not match</div> }</div>
        <button class="btn" [disabled]="loading()">{{ loading() ? 'Creating…' : 'Register and continue' }}</button>
      </form>
      <p class="hint" style="margin-top:14px">Already registered? <a routerLink="/login">Sign in</a></p>
    </div>`
})
export class RegisterPage {
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly otp = viewChild<OtpCodeInput>('otp');
  protected readonly loading = signal(false);
  protected readonly error = signal('');
  protected readonly otpError = signal('');
  protected readonly emailCodeSent = signal(false);
  protected readonly emailVerified = signal(false);
  protected readonly verificationToken = signal('');
  /** True when the bank already created this customer (they link a customer ID); false for a brand-new customer. */
  protected readonly bankCustomer = signal(false);
  protected readonly form = this.fb.nonNullable.group({
    username: ['', [Validators.required, Validators.minLength(3), Validators.maxLength(50), Validators.pattern(USERNAME_PATTERN), notCustomerId]],
    email: ['', [Validators.required, Validators.email]],
    phone: ['', [Validators.required, Validators.pattern(/^\+?\d{10,15}$/)]],
    password: ['', [Validators.required, Validators.minLength(8), Validators.maxLength(100)]],
    confirm: ['', Validators.required]
  }, { validators: matches });

  protected shown(name: 'username' | 'email' | 'phone' | 'password'): boolean { return errorShown(this.form.controls[name]); }

  protected mismatchShown(): boolean {
    const c = this.form.controls.confirm;
    return this.form.hasError('mismatch') && !!c.value && c.touched && c.dirty;
  }

  protected submit(): void {
    if (this.form.invalid) { revealErrors(this.form); return; }
    if (!this.verificationToken()) { this.error.set('Verify your email address with the code we send you before registering.'); return; }
    this.loading.set(true);
    this.error.set('');
    const { username, email, phone, password } = this.form.getRawValue();
    this.auth.register(username.trim(), email, phone, password, this.verificationToken(), this.bankCustomer()).subscribe({
      next: () => void this.router.navigate(['/onboarding'], { queryParams: { mode: this.bankCustomer() ? 'link' : 'new' } }),
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); }
    });
  }

  protected sendOtp(): void {
    const emailControl = this.form.controls.email;
    emailControl.markAsTouched();
    emailControl.markAsDirty();
    if (emailControl.invalid) return;
    this.loading.set(true);
    this.error.set('');
    this.otpError.set('');
    this.auth.sendEmailOtp(emailControl.value, this.bankCustomer()).subscribe({
      next: () => {
        const again = this.emailCodeSent();
        this.emailCodeSent.set(true); this.emailVerified.set(false); this.verificationToken.set(''); this.loading.set(false);
        if (again) this.otp()?.restart();
      },
      error: e => { (this.emailCodeSent() ? this.otpError : this.error).set(otpErrorMessage(e)); this.loading.set(false); }
    });
  }

  /** Switching type changes which checks the server runs, so any code already sent must be requested again. */
  protected setBankCustomer(value: boolean): void {
    if (this.bankCustomer() === value) return;
    this.bankCustomer.set(value);
    this.error.set('');
    this.emailChanged();
  }

  protected emailChanged(): void {
    this.emailCodeSent.set(false);
    this.emailVerified.set(false);
    this.verificationToken.set('');
    this.otpError.set('');
  }

  protected verifyCode(code: string): void {
    this.loading.set(true);
    this.otpError.set('');
    this.auth.verifyEmailOtp(this.form.controls.email.value, code).subscribe({
      next: response => { this.verificationToken.set(response.verificationToken); this.emailVerified.set(true); this.loading.set(false); },
      error: e => { this.otpError.set(otpErrorMessage(e)); this.loading.set(false); this.otp()?.clear(); }
    });
  }
}
