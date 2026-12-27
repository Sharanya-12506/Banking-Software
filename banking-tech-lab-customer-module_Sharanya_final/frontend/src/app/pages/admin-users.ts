import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ApiService } from '../core/api.service';
import { errorMessage } from '../core/errors';
import { FieldErrorComponent } from '../core/field-error';

/** ADMIN only: create BANK_OFFICER and ADMIN logins (public registration can only ever create CUSTOMER logins). */
@Component({
  selector: 'app-admin-users',
  imports: [ReactiveFormsModule, FieldErrorComponent],
  template: `
    <h1>Staff users</h1>
    <p class="sub">Create bank officer or administrator logins. Customers register themselves.</p>
    @if (error()) { <div class="alert error">{{ error() }}</div> }
    @if (message()) { <div class="alert ok">{{ message() }}</div> }
    <form class="card narrow" style="margin:0" [formGroup]="form" (ngSubmit)="submit()">
      <div class="field"><label>Username</label><input formControlName="username" [class.invalid]="form.controls.username.touched && form.controls.username.dirty && form.controls.username.invalid">
        <app-field-error [control]="form.controls.username" [messages]="{ required: 'Enter a username', minlength: 'Username must be at least 3 characters', maxlength: 'Username can be at most 50 characters' }" /></div>
      <div class="field"><label>Email</label><input type="email" formControlName="email" [class.invalid]="form.controls.email.touched && form.controls.email.dirty && form.controls.email.invalid">
        <app-field-error [control]="form.controls.email" [messages]="{ required: 'Enter an email address', email: 'Enter a valid email address, such as name@example.com' }" /></div>
      <div class="field"><label>Temporary password</label><div class="password-input-wrap">
        <input [type]="showPassword() ? 'text' : 'password'" formControlName="password" autocomplete="new-password" [class.invalid]="form.controls.password.touched && form.controls.password.dirty && form.controls.password.invalid">
        <app-field-error [control]="form.controls.password" [messages]="{ required: 'Enter a temporary password', minlength: 'The password must be at least 8 characters' }" />
        <button class="password-toggle" type="button" [attr.aria-label]="showPassword() ? 'Hide temporary password' : 'Show temporary password'"
          [attr.title]="showPassword() ? 'Hide temporary password' : 'Show temporary password'" (click)="showPassword.update(v => !v)">
          @if (showPassword()) {
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M3 3l18 18M10.6 10.6a2 2 0 002.8 2.8"/><path d="M9.9 5.2A10.8 10.8 0 0112 5c5 0 8.5 4.3 9.5 7-.4 1.1-1.3 2.4-2.6 3.6M6.2 6.2C3.9 7.7 2.8 10 2.5 12c1 2.7 4.5 7 9.5 7 1.5 0 2.8-.4 4-.9"/></svg>
          } @else {
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M2.5 12s3.5-7 9.5-7 9.5 7 9.5 7-3.5 7-9.5 7-9.5-7-9.5-7z"/><circle cx="12" cy="12" r="3"/></svg>
          }
        </button>
      </div>
        <div class="hint">At least 8 characters</div></div>
      <div class="field"><label>Role</label>
        <select formControlName="role"><option value="BANK_OFFICER">Bank officer</option><option value="ADMIN">Administrator</option></select></div>
      <button class="btn" [disabled]="form.invalid || loading()">Create user</button>
    </form>
  `
})
export class AdminUsersPage {
  private readonly fb = inject(FormBuilder);
  private readonly api = inject(ApiService);
  protected readonly loading = signal(false);
  protected readonly error = signal('');
  protected readonly message = signal('');
  protected readonly showPassword = signal(false);
  protected readonly form = this.fb.nonNullable.group({
    username: ['', [Validators.required, Validators.minLength(3), Validators.maxLength(50)]],
    email: ['', [Validators.required, Validators.email]],
    password: ['', [Validators.required, Validators.minLength(8)]],
    role: ['BANK_OFFICER', Validators.required]
  });

  protected submit(): void {
    if (this.form.invalid) { return; }
    this.loading.set(true);
    this.error.set('');
    this.message.set('');
    const v = this.form.getRawValue();
    this.api.createStaffUser(v).subscribe({
      next: () => { this.message.set(`${v.role} "${v.username}" created.`); this.form.reset({ role: 'BANK_OFFICER' }); this.loading.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); }
    });
  }
}
