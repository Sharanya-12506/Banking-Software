import { Component, input } from '@angular/core';
import { AbstractControl, FormGroup } from '@angular/forms';

/**
 * Whether a field's error should show: only once the person has changed the field and left it, or pressed submit
 * (see {@link revealErrors}). Simply passing through a field (or clicking the language picker) shows nothing.
 */
export function errorShown(c: AbstractControl): boolean {
  return c.invalid && c.touched && c.dirty;
}

/** On submit: show every field's error, including fields the person never touched. */
export function revealErrors(form: FormGroup): void {
  for (const c of Object.values(form.controls)) {
    c.markAsTouched();
    c.markAsDirty();
  }
}

/**
 * A field's message, shown directly under the field (see {@link errorShown} for when). Pass the field's control and
 * the message for each error key, e.g. { required: 'Enter your username' }. role="alert" makes screen readers
 * announce it when it appears.
 */
@Component({
  selector: 'app-field-error',
  template: `@if (text(); as message) { <div class="err-text" role="alert">{{ message }}</div> }`
})
export class FieldErrorComponent {
  readonly control = input.required<AbstractControl>();
  readonly messages = input<Record<string, string>>({});

  text(): string | null {
    const c = this.control();
    if (!errorShown(c)) return null;
    const messages = this.messages();
    for (const [key, value] of Object.entries(c.errors ?? {})) {
      if (messages[key]) return messages[key];
      if (typeof value === 'string') return value; // validators that carry their own message (core/id-format)
    }
    return 'Check this field';
  }
}
