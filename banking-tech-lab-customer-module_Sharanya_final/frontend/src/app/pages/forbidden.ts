import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../core/auth.service';

@Component({
  selector: 'app-forbidden',
  imports: [RouterLink],
  template: `
    <div class="card narrow">
      <h1>Not allowed</h1>
      <p class="sub">Your role does not have access to that page.</p>
      <a class="btn" [routerLink]="auth.homeFor(auth.role())">Back to my area</a>
    </div>`
})
export class ForbiddenPage { protected readonly auth = inject(AuthService); }
