import { Component, effect, inject, OnDestroy } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from './core/auth.service';
import { businessNow } from './core/business-time';
import { ThemeService } from './core/theme.service';

/** Sign out after this long with no mouse, keyboard, touch or scroll activity. */
const IDLE_LOGOUT_MS = 15 * 60_000;

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  templateUrl: './app.html'
})
export class App implements OnDestroy {
  protected readonly auth = inject(AuthService);
  protected readonly theme = inject(ThemeService);
  protected readonly businessNow = businessNow;
  private idleTimer?: ReturnType<typeof setTimeout>;

  constructor() {
    for (const event of ['pointerdown', 'keydown', 'mousemove', 'touchstart', 'scroll']) {
      window.addEventListener(event, this.resetIdleTimer, { passive: true });
    }
    this.resetIdleTimer();
    effect(() => {
      if (this.auth.isLoggedIn()) this.resetIdleTimer();
      else if (this.idleTimer) clearTimeout(this.idleTimer);
    });
  }

  private readonly resetIdleTimer = (): void => {
    if (this.idleTimer) clearTimeout(this.idleTimer);
    if (this.auth.isLoggedIn()) this.idleTimer = setTimeout(() => this.auth.logout(true), IDLE_LOGOUT_MS);
  };

  ngOnDestroy(): void {
    if (this.idleTimer) clearTimeout(this.idleTimer);
    for (const event of ['pointerdown', 'keydown', 'mousemove', 'touchstart', 'scroll']) {
      window.removeEventListener(event, this.resetIdleTimer);
    }
  }
}
