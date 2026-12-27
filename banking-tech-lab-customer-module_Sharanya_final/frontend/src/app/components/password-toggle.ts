import { Component, input, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';

/** A password field with a show / hide button (sign in, register, reset password). */
@Component({
  selector: 'app-password-toggle',
  imports: [ReactiveFormsModule],
  template: `
    <div class="password-input-wrap">
      <input [id]="inputId()" [type]="visible() ? 'text' : 'password'" [formControl]="control()" [attr.autocomplete]="autocomplete()"
        [class.invalid]="invalid()" [attr.aria-invalid]="invalid()">
      <button class="password-toggle" type="button" [attr.aria-pressed]="visible()"
        [attr.aria-label]="visible() ? 'Hide ' + label() : 'Show ' + label()" [attr.title]="visible() ? 'Hide ' + label() : 'Show ' + label()"
        (click)="visible.update(v => !v)">
        @if (visible()) {
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M3 3l18 18M10.6 10.6a2 2 0 002.8 2.8"/><path d="M9.9 5.2A10.8 10.8 0 0112 5c5 0 8.5 4.3 9.5 7-.4 1.1-1.3 2.4-2.6 3.6M6.2 6.2C3.9 7.7 2.8 10 2.5 12c1 2.7 4.5 7 9.5 7 1.5 0 2.8-.4 4-.9"/></svg>
        } @else {
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M2.5 12s3.5-7 9.5-7 9.5 7 9.5 7-3.5 7-9.5 7-9.5-7-9.5-7z"/><circle cx="12" cy="12" r="3"/></svg>
        }
      </button>
    </div>
  `
})
export class PasswordToggle {
  readonly control = input.required<FormControl<string>>();
  readonly inputId = input.required<string>();
  readonly autocomplete = input('current-password');
  /** Read out with Show / Hide: "password" or "confirm password". */
  readonly label = input('password');
  readonly invalid = input(false);
  protected readonly visible = signal(false);
}
