import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { AuthService } from './auth.service';

const PUBLIC = ['/api/auth/login', '/api/auth/register', '/api/auth/email-otp/'];
/** Backends behind the dev proxy that take the same login token. */
const SECURED = ['/api', '/savings-accounts', '/fd-accounts', '/fd-open-requests', '/report', '/business-clock', '/batch-jobs', '/gl-accounts'];

/** Attaches the JWT to every API call and signs the user out when the server says the token is no longer valid. */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  const auth = inject(AuthService);
  const token = auth.token();
  const isPublic = PUBLIC.some(u => req.url.startsWith(u));
  const outgoing = token && !isPublic && SECURED.some(p => req.url.startsWith(p))
    ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } })
    : req;
  return next(outgoing).pipe(
    catchError(err => {
      if (err?.status === 401 && token && !isPublic) { auth.logout(true); }
      return throwError(() => err);
    })
  );
};
