import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/**
 * Formats of KYC documents and contact values, the same rules the customer service enforces
 * (backend util/ValueValidator). Types without an entry have no format rule.
 */
const FORMATS: Record<string, { pattern: RegExp; hint: string; message: string }> = {
  AADHAAR: { pattern: /^\d{12}$/, hint: '12 digits, e.g. 123456789012',
    message: 'Aadhaar number must be exactly 12 digits, e.g. 123456789012' },
  PAN: { pattern: /^[A-Z]{5}[0-9]{4}[A-Z]$/i, hint: '5 letters, 4 digits, 1 letter, e.g. ABCDE1234F',
    message: 'PAN must be 5 letters, 4 digits and 1 letter, e.g. ABCDE1234F' },
  PASSPORT: { pattern: /^[A-Z][0-9]{7}$/i, hint: '1 letter and 7 digits, e.g. A1234567',
    message: 'Passport number must be 1 letter followed by 7 digits, e.g. A1234567' },
  MOBILE: { pattern: /^\+?\d{10,15}$/, hint: '10 to 15 digits, optional leading +',
    message: 'Mobile number must be 10 to 15 digits, with an optional leading +' },
  EMAIL: { pattern: /^[^@\s]+@[^@\s]+\.[^@\s]+$/, hint: 'e.g. name@example.com',
    message: 'Enter a valid email address, such as name@example.com' }
};

/** Format hint for a document or contact type (empty when the type has no rule). */
export function formatHint(type: string | null | undefined): string {
  return FORMATS[(type ?? '').toUpperCase()]?.hint ?? '';
}

/** The message for a value that breaks its type's format, or null when it is fine (or empty, or has no rule). */
export function formatError(type: string | null | undefined, value: string | null | undefined): string | null {
  const rule = FORMATS[(type ?? '').toUpperCase()];
  const v = (value ?? '').trim();
  return rule && v && !rule.pattern.test(v) ? rule.message : null;
}

/**
 * Validator for a document-number control whose type is a sibling control (e.g. docType).
 * The error value is the message itself, which app-field-error shows. Re-run it when the type changes.
 */
export function idFormatValidator(typeControlName: string): ValidatorFn {
  return (control: AbstractControl): ValidationErrors | null => {
    const message = formatError(control.parent?.get(typeControlName)?.value, control.value);
    return message ? { idFormat: message } : null;
  };
}
