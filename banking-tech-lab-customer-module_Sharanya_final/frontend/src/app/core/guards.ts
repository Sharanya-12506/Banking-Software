import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';
import { Role } from './models';

/** Route guard: signed in AND holding one of the given roles. The backend enforces the same rules independently. */
export const roleGuard = (...roles: Role[]): CanActivateFn => () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  if (!auth.isLoggedIn()) { return router.createUrlTree(['/login']); }
  const role = auth.role();
  return role && roles.includes(role) ? true : router.createUrlTree(['/forbidden']);
};
