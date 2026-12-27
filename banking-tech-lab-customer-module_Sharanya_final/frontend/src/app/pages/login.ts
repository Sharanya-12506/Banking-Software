import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { errorMessage } from '../core/errors';
import { FieldErrorComponent, errorShown, revealErrors } from '../core/field-error';
import { PasswordToggle } from '../components/password-toggle';

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule, RouterLink, FieldErrorComponent, PasswordToggle],
  template: `
    <div class="card narrow">
      <h1>Sign in</h1>
      <p class="sub">Customers, bank officers and administrators sign in here.</p>
      @if (expired) { <div class="alert warn">Your session expired. Please sign in again.</div> }
      @if (reset) { <div class="alert ok" role="status">Your password was changed. Sign in with your new password.</div> }
      @if (error()) { <div class="alert error" role="alert">{{ error() }}</div> }
      <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
        <div class="field"><label for="login-id">Username, email or customer ID</label>
          <input id="login-id" formControlName="username" autocomplete="username" [class.invalid]="shown('username')">
          <app-field-error [control]="form.controls.username" [messages]="{ required: 'Enter your username, email or customer ID' }" />
        </div>
        <div class="field"><label for="login-password">Password</label>
          <app-password-toggle inputId="login-password" [control]="form.controls.password" autocomplete="current-password"
            label="password" [invalid]="shown('password')" />
          <app-field-error [control]="form.controls.password" [messages]="{ required: 'Enter your password' }" /></div>
        <button class="btn" [disabled]="loading()">{{ loading() ? 'Signing in…' : 'Sign in' }}</button>
      </form>
      <p class="hint" style="margin-top:14px"><a routerLink="/forgot-password">Forgot password?</a></p>
      <p class="hint">New here? <a routerLink="/register">Create an account</a></p>
    </div>`
})
export class LoginPage {
  private readonly fb = inject(FormBuilder);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly query = inject(ActivatedRoute).snapshot.queryParamMap;
  protected readonly expired = !!this.query.get('expired');
  protected readonly reset = !!this.query.get('reset');
  protected readonly loading = signal(false);
  protected readonly error = signal('');
  protected readonly form = this.fb.nonNullable.group({
    username: ['', Validators.required],
    password: ['', Validators.required]
  });

  protected shown(name: 'username' | 'password'): boolean { return errorShown(this.form.controls[name]); }

  protected submit(): void {
    if (this.form.invalid) { revealErrors(this.form); return; }
    this.loading.set(true);
    this.error.set('');
    const { username, password } = this.form.getRawValue();
    this.auth.login(username.trim(), password).subscribe({
      next: r => void this.router.navigateByUrl(this.auth.homeFor(r.role)),
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); }
    });
  }
}
