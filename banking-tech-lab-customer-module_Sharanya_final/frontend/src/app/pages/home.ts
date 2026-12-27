import { Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '../core/auth.service';

@Component({
  selector: 'app-home',
  imports: [RouterLink],
  template: `
    <section class="hero">
      <div class="hero-copy">
        @if (auth.isLoggedIn()) {
          <p class="eyebrow">Signed in as <span class="chip role">{{ auth.role() }}</span></p>
          <h1>Welcome back, {{ auth.username() }}</h1>
          <p class="lead">Pick up where you left off, or jump straight to rates, the calculator and your deposits below.</p>
          <div class="row">
            <a class="btn cta" [routerLink]="auth.homeFor(auth.role())">Go to my dashboard</a>
          </div>
        } @else {
          <p class="eyebrow">Banking for individuals and businesses</p>
          <h1>Savings and fixed deposits, without the branch queue.</h1>
          <p class="lead">Register, complete your KYC online and manage your accounts securely. See today's rates and run the numbers before you sign up.</p>
          <div class="row">
            <a class="btn cta" routerLink="/register">Open an account</a>
            <a class="btn ghost-light" routerLink="/login">Sign in</a>
          </div>
        }
      </div>
      <div class="bank-visual" aria-hidden="true">
        <div class="bcard">
          <div class="bcard-top">
            <span class="bcard-brand"><b>MANI</b>VAULT</span>
            <svg viewBox="0 0 24 24" class="nfc"><path d="M8 8.5a5 5 0 010 7M11.5 6a8.5 8.5 0 010 12M15 3.5a12 12 0 010 17"/></svg>
          </div>
          <span class="chipmark"></span>
          <div class="bcard-no">••••&nbsp;&nbsp;••••&nbsp;&nbsp;••••&nbsp;&nbsp;4821</div>
          <div class="bcard-foot"><span>SAVINGS ACCOUNT</span><span>VALID THRU 09/29</span></div>
        </div>
        <div class="fdpanel">
          <div class="fd-head"><span>Fixed deposit</span><em>Active</em></div>
          <div class="fd-amt">₹5,00,000</div>
          <div class="fd-meta"><span>7.10% p.a.</span><span>Matures 12/03/2028</span></div>
          <div class="fd-bar"><i></i></div>
          <div class="fd-note">Sample view</div>
        </div>
      </div>
    </section>

    @if (!auth.isLoggedIn()) {
      <h2 class="section">Look around first</h2>
      <div class="tiles two">
        <a class="tile" routerLink="/rates">
          <span class="ico"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M19 5L5 19"/><circle cx="7" cy="7" r="2.2"/><circle cx="17" cy="17" r="2.2"/></svg></span>
          <h3>FD interest rates</h3>
          <p>Today's fixed deposit products and rates by tenure. No account needed.</p>
          <span class="go">View rates →</span>
        </a>
        <a class="tile" routerLink="/calculator">
          <span class="ico"><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="5" y="3" width="14" height="18" rx="2"/><path d="M8.5 7.5h7M8.5 12h.01M12 12h.01M15.5 12h.01M8.5 16h.01M12 16h.01M15.5 16h.01"/></svg></span>
          <h3>FD calculator</h3>
          <p>Estimate the maturity amount of a fixed deposit. No account needed.</p>
          <span class="go">Open calculator →</span>
        </a>
      </div>

      <h2 class="section">Getting started</h2>
      <ol class="path">
        <li><span class="n">1</span><div><h3>Register</h3><p>Create your login in a couple of minutes.</p></div></li>
        <li><span class="n">2</span><div><h3>Complete KYC</h3><p>Submit your details online; a bank officer verifies and activates your profile.</p></div></li>
        <li><span class="n">3</span><div><h3>Open a deposit</h3><p>Send a fixed deposit request, which a bank officer approves.</p></div></li>
      </ol>
    } @else {
      <h2 class="section">Quick access</h2>
      <div class="tiles">
        <a class="tile" routerLink="/rates">
          <span class="ico"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M19 5L5 19"/><circle cx="7" cy="7" r="2.2"/><circle cx="17" cy="17" r="2.2"/></svg></span>
          <h3>FD interest rates</h3>
          <p>Today's fixed deposit products and rates by tenure.</p>
        </a>
        <a class="tile" routerLink="/calculator">
          <span class="ico"><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="5" y="3" width="14" height="18" rx="2"/><path d="M8.5 7.5h7M8.5 12h.01M12 12h.01M15.5 12h.01M8.5 16h.01M12 16h.01M15.5 16h.01"/></svg></span>
          <h3>FD calculator</h3>
          <p>Estimate the maturity amount of a fixed deposit.</p>
        </a>
        <a class="tile" routerLink="/products">
          <span class="ico"><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="3.5" y="3.5" width="7" height="7" rx="1.5"/><rect x="13.5" y="3.5" width="7" height="7" rx="1.5"/><rect x="3.5" y="13.5" width="7" height="7" rx="1.5"/><rect x="13.5" y="13.5" width="7" height="7" rx="1.5"/></svg></span>
          <h3>Bank products</h3>
          <p>Savings and fixed deposit products with today's rates (Product &amp; Pricing).</p>
        </a>
        <a class="tile" routerLink="/fd">
          <span class="ico"><svg viewBox="0 0 24 24" aria-hidden="true"><rect x="4" y="10" width="16" height="10" rx="2"/><path d="M8 10V7a4 4 0 018 0v3M12 14v2"/></svg></span>
          <h3>Fixed deposits</h3>
          <p>Open a fixed deposit, see yours, withdraw early or renew at maturity.</p>
        </a>
        <a class="tile" routerLink="/reports">
          <span class="ico"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 3h8l4 4v14H6z"/><path d="M14 3v4h4M9 13h6M9 17h6"/></svg></span>
          <h3>Reports</h3>
          <p>Your FD portfolio, or the bank-wide FD summary, downloadable as CSV.</p>
        </a>
        @if (auth.role() === 'BANK_OFFICER' || auth.role() === 'ADMIN') {
          <a class="tile" routerLink="/fd/operations">
            <span class="ico"><svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="3"/><path d="M12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.1 2.1M16.3 16.3l2.1 2.1M5.6 18.4l2.1-2.1M16.3 7.7l2.1-2.1"/></svg></span>
            <h3>FD operations</h3>
            <p>Business date, batch runs, GL balances and interest previews.</p>
          </a>
        }
      </div>
    }
  `,
  styles: [`
    .hero {
      position: relative; overflow: hidden;
      display: grid; grid-template-columns: minmax(0, 1.25fr) minmax(0, .75fr); align-items: center; gap: 24px;
      padding: 52px 52px 48px; margin-bottom: 36px; border-radius: 18px;
      background:
        radial-gradient(60% 90% at 88% 10%, rgba(102,136,190,.38), transparent 70%),
        linear-gradient(135deg, var(--hero-from), var(--hero-to));
      color: #fff;
    }
    .hero-copy { position: relative; z-index: 1; }
    .eyebrow { margin: 0 0 14px; font-size: 12.5px; font-weight: 600; letter-spacing: 1.1px; text-transform: uppercase; color: #8fc4e8; display: flex; align-items: center; gap: 10px; }
    .eyebrow .chip.role { text-transform: none; letter-spacing: .4px; background: rgba(54,146,207,.24); color: #cfe6f6; }
    .hero h1 { margin: 0 0 14px; font-size: clamp(28px, 3.6vw, 40px); line-height: 1.12; letter-spacing: -.8px; color: #fff; max-width: 17em; font-weight: 650; }
    .lead { margin: 0 0 26px; max-width: 34em; font-size: 16px; line-height: 1.55; color: #c0d5e4; }
    .btn.cta { background: #3692cf; color: #0d111c; padding: 11px 22px; }
    .btn.cta:hover { background: #5aa8da; }
    .btn.ghost-light { background: transparent; color: #fff; border: 1px solid rgba(192,213,228,.45); padding: 11px 22px; }
    .btn.ghost-light:hover { background: rgba(192,213,228,.12); }


    .section { margin: 0 0 14px; font-size: 13px; text-transform: uppercase; letter-spacing: 1px; color: var(--muted); font-weight: 600; }
    .tiles { display: grid; grid-template-columns: repeat(auto-fill, minmax(250px, 1fr)); gap: 16px; margin-bottom: 36px; }
    .tiles.two { grid-template-columns: repeat(2, minmax(0, 1fr)); }
    @media (max-width: 640px) { .tiles.two { grid-template-columns: 1fr; } }
    .tile {
      display: flex; flex-direction: column; gap: 4px; padding: 22px; text-decoration: none; color: var(--text);
      background: var(--card); border: 1px solid var(--line); border-radius: 14px; box-shadow: var(--shadow);
      transition: border-color .15s, transform .15s;
    }
    .tile:hover { border-color: var(--accent-2); transform: translateY(-2px); }
    .tile h3 { margin: 10px 0 0; font-size: 16px; font-weight: 650; color: var(--navy); }
    .tile p { margin: 0; font-size: 14px; color: var(--muted); }
    .tile .go { margin-top: 12px; font-size: 13.5px; font-weight: 600; color: var(--link); }
    .ico { display: grid; place-items: center; width: 42px; height: 42px; border-radius: 11px; background: var(--accent-soft); color: var(--link); }
    .ico svg { width: 22px; height: 22px; fill: none; stroke: currentColor; stroke-width: 1.7; stroke-linecap: round; stroke-linejoin: round; }

    .path { list-style: none; margin: 0 0 12px; padding: 0; display: grid; grid-template-columns: repeat(auto-fit, minmax(240px, 1fr)); gap: 0; background: var(--card); border: 1px solid var(--line); border-radius: 14px; overflow: hidden; box-shadow: var(--shadow); }
    .path li { display: flex; gap: 14px; padding: 22px; border-right: 1px solid var(--line); }
    .path li:last-child { border-right: 0; }
    .path .n { flex: none; display: grid; place-items: center; width: 30px; height: 30px; border-radius: 50%; border: 1.5px solid var(--accent-2); color: var(--link); font-weight: 650; font-size: 14px; font-variant-numeric: tabular-nums; }
    .path h3 { margin: 3px 0 4px; font-size: 15px; color: var(--navy); }
    .path p { margin: 0; font-size: 13.5px; color: var(--muted); }

    @media (max-width: 860px) {
      .hero { grid-template-columns: 1fr; padding: 34px 24px; }
        .path li { border-right: 0; border-bottom: 1px solid var(--line); }
      .path li:last-child { border-bottom: 0; }
    }
  `]
})
export class HomePage {
  protected readonly auth = inject(AuthService);
}
