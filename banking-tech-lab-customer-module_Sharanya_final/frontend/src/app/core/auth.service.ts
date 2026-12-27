import { HttpClient } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, switchMap, tap } from 'rxjs';
import { EmailOtpVerificationResponse, LoginResponse, RegisterResponse, Role } from './models';

interface Claims { sub: string; role: Role; exp: number; }

function decode(token: string | null): Claims | null {
  if (!token) { return null; }
  try {
    const payload = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    return JSON.parse(atob(payload)) as Claims;
  } catch {
    return null;
  }
}

function read(): string | null {
  try { return sessionStorage.getItem('bank.token'); } catch { return null; }
}

/**
 * Holds the JWT. The token lives in sessionStorage (cleared when the tab closes). The role shown in the UI
 * is only used to show or hide screens; the server re-checks the role on every request, so tampering with it
 * client-side gains nothing.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly router = inject(Router);

  private readonly tokenSignal = signal<string | null>(read());
  readonly token = this.tokenSignal.asReadonly();
  private readonly claims = computed(() => decode(this.tokenSignal()));
  readonly role = computed<Role | null>(() => this.claims()?.role ?? null);
  readonly username = computed(() => this.claims()?.sub ?? null);
  readonly isLoggedIn = computed(() => {
    const c = this.claims();
    return !!c && c.exp * 1000 > Date.now();
  });

  login(username: string, password: string): Observable<LoginResponse> {
    return this.http.post<LoginResponse>('/api/auth/login', { username, password }).pipe(
      tap(r => {
        try { sessionStorage.setItem('bank.token', r.token); } catch { /* storage unavailable */ }
        this.tokenSignal.set(r.token);
      })
    );
  }

  /** bankCustomer: the bank already created this customer, so the email and phone must match its record. */
  sendEmailOtp(email: string, bankCustomer: boolean): Observable<void> {
    return this.http.post<void>('/api/auth/email-otp/send', { email, bankCustomer });
  }

  verifyEmailOtp(email: string, code: string): Observable<EmailOtpVerificationResponse> {
    return this.http.post<EmailOtpVerificationResponse>('/api/auth/email-otp/verify', { email, code });
  }

  register(username: string, email: string, phone: string, password: string, emailVerificationToken: string,
           bankCustomer: boolean): Observable<LoginResponse> {
    return this.http.post<RegisterResponse>('/api/auth/register', { username, email, phone, password, emailVerificationToken, bankCustomer }).pipe(
      switchMap(() => this.login(username, password))
    );
  }

  /** Forgot password, step 1. The answer is the same whether or not an account has this email. */
  sendPasswordResetCode(email: string): Observable<{ message: string }> {
    return this.http.post<{ message: string }>('/api/auth/password-reset/send', { email });
  }

  verifyPasswordResetCode(email: string, code: string): Observable<{ resetToken: string }> {
    return this.http.post<{ resetToken: string }>('/api/auth/password-reset/verify', { email, code });
  }

  /** Sets the new password. The person is not signed in: they go back to sign in with it. */
  resetPassword(email: string, resetToken: string, newPassword: string): Observable<void> {
    return this.http.post<void>('/api/auth/password-reset/complete', { email, resetToken, newPassword });
  }

  logout(expired = false): void {
    try { sessionStorage.removeItem('bank.token'); } catch { /* ignore */ }
    this.tokenSignal.set(null);
    void this.router.navigate(['/login'], expired ? { queryParams: { expired: 1 } } : {});
  }

  homeFor(role: Role | null): string {
    return role === 'CUSTOMER' ? '/profile' : role ? '/staff/customers' : '/login';
  }
}
