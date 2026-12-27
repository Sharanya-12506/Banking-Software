import { HttpErrorResponse } from '@angular/common/http';

/** Turns any backend error body (ErrorResponse, validationErrors map, or nothing) into a readable message. */
export function errorMessage(err: unknown): string {
  if (err instanceof HttpErrorResponse) {
    if (err.status === 0) { return 'Cannot reach the server. Is the backend running?'; }
    const body = err.error;
    if (body && typeof body === 'object') {
      if (body.validationErrors) { return Object.values(body.validationErrors as Record<string, string>).join(' • '); }
      if (body.message) { return String(body.message); }
    }
    if (err.status === 403) { return 'You are not allowed to do that.'; }
    if (err.status === 401) { return 'Please sign in again.'; }
    return `Request failed (${err.status})`;
  }
  return 'Something went wrong';
}

export function isProfileNotFound(err: unknown): boolean {
  return err instanceof HttpErrorResponse && err.status === 404 && err.error?.code === 'PROFILE_NOT_FOUND';
}

/** Today's business date (the FD business clock), YYYY-MM-DD. */
export { today } from './business-time';

export function maskLast4(v: string): string {
  return v.length <= 4 ? '*'.repeat(v.length) : '*'.repeat(v.length - 4) + v.slice(-4);
}
