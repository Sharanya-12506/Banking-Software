import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { forkJoin, Observable } from 'rxjs';
import { AuthService } from '../core/auth.service';
import { businessNow, setBusinessDateTime } from '../core/business-time';
import { errorMessage } from '../core/errors';
import { FdApi } from '../core/fd-api.service';
import { BatchRun, BusinessClock, FdAccount, GlAccount, InterestPreview } from '../core/fd.models';
import { MoneyPipe } from '../core/money';

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** The ISO date (yyyy-mm-dd) one day after {@code iso}. */
function dayAfter(iso: string): string {
  const d = new Date(iso + 'T00:00:00Z');
  d.setUTCDate(d.getUTCDate() + 1);
  return d.toISOString().slice(0, 10);
}

/**
 * Operations for bank officers and admins. Officers see the business date, GL balances and any
 * account's interest preview. Admins also move the date, run end of day and run batch jobs.
 * Withdrawals and renewals are on the account page (linked from the lookup).
 */
@Component({
  selector: 'app-fd-operations',
  imports: [FormsModule, RouterLink, DatePipe, DecimalPipe, MoneyPipe],
  template: `
    <h1>FD operations</h1>
    <p class="sub">{{ accessNote() }}</p>

    @if (error()) { <div class="alert error">{{ error() }}</div> }
    @if (notice()) { <div class="alert ok">{{ notice() }}</div> }

    <div class="grid two">
      <div class="card">
        <h2>Business date</h2>
        @if (clock(); as c) {
          <dl class="facts">
            <div><dt>Business date</dt><dd>{{ c.businessDate }}</dd></div>
            <div><dt>Business time</dt><dd class="mono">{{ businessNow() }}</dd></div>
            <div><dt>Previous date</dt><dd>{{ c.previousBusinessDate || '—' }}</dd></div>
            <div><dt>End of day</dt><dd><span class="chip {{ c.eodStatus }}">{{ c.eodStatus || '—' }}</span></dd></div>
            <div><dt>Last end of day</dt><dd>{{ c.lastEodTs ? (c.lastEodTs | date:'d MMM y, HH:mm') : '—' }}</dd></div>
          </dl>
        }
        @if (isAdmin()) {
          <p class="hint">Moving forward runs end of day (interest accrual, maturity, savings interest) for every day it
            skips, then starts the new day at 00:00:00. End of day also runs by itself when the business clock passes midnight.</p>
          <div class="field">
            <label for="clockDate">Move to a later business date</label>
            <div class="row">
              <input id="clockDate" type="date" [min]="minClockDate()" [(ngModel)]="clockDate" [class.invalid]="errors()['clockDate']">
              <button class="btn small" [disabled]="busy()" (click)="setDate()">Set date</button>
            </div>
            @if (errors()['clockDate']; as m) { <div class="err-text">{{ m }}</div> }
          </div>
          <div class="field">
            <label for="days">Move the date forward by</label>
            <div class="row">
              <input id="days" type="number" min="1" step="1" [(ngModel)]="days" [class.invalid]="errors()['days']" style="max-width:120px">
              <button class="btn ghost small" [disabled]="busy()" (click)="advance()">Advance</button>
            </div>
            @if (errors()['days']; as m) { <div class="err-text">{{ m }}</div> }
          </div>
          <button class="btn" [disabled]="busy()" (click)="runEod()">Run end of day now (go to next day, 00:00:00)</button>
        }
      </div>

      <div class="card">
        <h2>GL balances</h2>
        <table>
          <thead><tr><th>Code</th><th>Name</th><th>Type</th><th class="num">Balance</th></tr></thead>
          <tbody>
            @for (g of gl(); track g.glCd) {
              <tr>
                <td class="mono">{{ g.glCd }}</td>
                <td>{{ g.name }}</td>
                <td>{{ g.type }}</td>
                <td class="num">{{ g.currentBalance | money:g.currencyCode }}</td>
              </tr>
            } @empty {
              <tr><td colspan="4" class="muted">No GL accounts.</td></tr>
            }
          </tbody>
        </table>
      </div>
    </div>

    @if (isAdmin()) {
      <div class="card">
        <h2>Batch jobs</h2>
        <div class="toolbar">
          <div class="field">
            <label for="batchDate">Business date for the run</label>
            <input id="batchDate" type="date" [(ngModel)]="batchDate" [class.invalid]="errors()['batchDate']">
            @if (errors()['batchDate']; as m) { <div class="err-text">{{ m }}</div> }
          </div>
          <button class="btn small" [disabled]="busy()" (click)="runJob('ACCRUAL')">Run accrual</button>
          <button class="btn small" [disabled]="busy()" (click)="runJob('MATURITY')">Run maturity</button>
        </div>
        <table>
          <thead>
            <tr>
              <th>Run</th><th>Job</th><th>Business date</th><th>Status</th>
              <th class="num">Read</th><th class="num">Written</th><th class="num">Skipped</th>
              <th>Finished</th><th>Error</th>
            </tr>
          </thead>
          <tbody>
            @for (r of runs(); track r.fdjbId) {
              <tr>
                <td>{{ r.fdjbId }}</td>
                <td>{{ r.jobName }}</td>
                <td>{{ r.businessDt }}</td>
                <td><span class="chip {{ r.status }}">{{ r.status }}</span></td>
                <td class="num">{{ r.readCnt }}</td>
                <td class="num">{{ r.writeCnt }}</td>
                <td class="num">{{ r.skipCnt }}</td>
                <td>{{ r.endTs ? (r.endTs | date:'d MMM y, HH:mm') : '—' }}</td>
                <td class="muted">{{ r.errorMsg || '' }}</td>
              </tr>
            } @empty {
              <tr><td colspan="9" class="muted">No batch runs yet.</td></tr>
            }
          </tbody>
        </table>
      </div>
    }

    <div class="card">
      <h2>Find an account</h2>
      <form class="toolbar" (ngSubmit)="lookup()">
        <div class="field">
          <label for="key">Account number or FDA ID</label>
          <input id="key" name="key" [(ngModel)]="key" placeholder="FD0010000056" [class.invalid]="errors()['key']">
          @if (errors()['key']; as m) { <div class="err-text">{{ m }}</div> }
        </div>
        <button class="btn" type="submit" [disabled]="busy()">Find</button>
      </form>

      @if (account(); as a) {
        <dl class="facts">
          <div><dt>Account number</dt><dd class="mono">{{ a.acctNum }}</dd></div>
          <div><dt>Status</dt><dd><span class="chip {{ a.status }}">{{ a.status }}</span></dd></div>
          <div><dt>Customer</dt><dd>{{ a.custNameSnap }} ({{ a.custId }})</dd></div>
          <div><dt>Product</dt><dd>{{ a.prdNameSnap || a.productCode }}</dd></div>
          <div><dt>Principal</dt><dd>{{ a.principalAmt | money:a.currencyCode:a.ccyDecimals }}</dd></div>
          <div><dt>Current balance</dt><dd>{{ a.principalBal | money:a.currencyCode:a.ccyDecimals }}</dd></div>
          <div><dt>Accrued interest</dt><dd>{{ a.accruedIntAmt | money:a.currencyCode:a.ccyDecimals }}</dd></div>
          <div><dt>Rate</dt><dd>{{ a.intRt == null ? '—' : (a.intRt | number:'1.2-2') + '%' }}</dd></div>
          <div><dt>Maturity date</dt><dd>{{ a.matDt | date:'d MMM y' }}</dd></div>
        </dl>
        <p><a class="btn ghost small" [routerLink]="['/fd', a.fdaId]">Open the account (transactions, withdrawal, renewal)</a></p>

        <h3>Interest preview</h3>
        <p class="muted">Works out the interest for a period on this account. Nothing is posted.</p>
        <form class="toolbar" (ngSubmit)="calculate()">
          <div class="field">
            <label for="start">From</label>
            <input id="start" type="date" name="start" [(ngModel)]="periodStart" [class.invalid]="errors()['start']">
            @if (errors()['start']; as m) { <div class="err-text">{{ m }}</div> }
          </div>
          <div class="field">
            <label for="end">To</label>
            <input id="end" type="date" name="end" [(ngModel)]="periodEnd" [class.invalid]="errors()['end']">
            @if (errors()['end']; as m) { <div class="err-text">{{ m }}</div> }
          </div>
          <button class="btn small" type="submit" [disabled]="busy()">Calculate</button>
        </form>
        @if (previewResult(); as p) {
          <dl class="facts">
            <div><dt>Principal</dt><dd>{{ p.principal | money:p.currencyCode }}</dd></div>
            <div><dt>Rate</dt><dd>{{ p.rate | number:'1.2-2' }}%</dd></div>
            <div><dt>Days</dt><dd>{{ p.days }} ({{ p.dayCountConvention }})</dd></div>
            <div><dt>Interest for the period</dt><dd>{{ p.interestAmount | money:p.currencyCode }}</dd></div>
            <div><dt>Paid out during the period</dt><dd>{{ p.interestPaidOut | money:p.currencyCode }}</dd></div>
            <div><dt>Value at the period end</dt><dd>{{ p.maturityValue | money:p.currencyCode }}</dd></div>
          </dl>
        }
      }
    </div>
  `
})
export class FdOperationsPage implements OnInit {
  private readonly fd = inject(FdApi);
  private readonly auth = inject(AuthService);

  protected readonly isAdmin = computed(() => this.auth.role() === 'ADMIN');
  protected readonly accessNote = computed(() => this.isAdmin()
    ? `Signed in as ${this.auth.username()} (admin).`
    : `Signed in as ${this.auth.username()} (bank officer). Changing the business date and running batches is for admins.`);

  protected readonly clock = signal<BusinessClock | null>(null);
  protected readonly gl = signal<GlAccount[]>([]);
  protected readonly runs = signal<BatchRun[]>([]);
  protected readonly account = signal<FdAccount | null>(null);
  protected readonly previewResult = signal<InterestPreview | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly notice = signal('');
  protected readonly errors = signal<Record<string, string>>({});

  protected clockDate = '';
  /** Earliest date the picker offers: the day after the current business date. */
  protected readonly minClockDate = computed(() => {
    const c = this.clock();
    return c ? dayAfter(c.businessDate) : '';
  });
  protected days: number | null = 1;
  protected readonly businessNow = businessNow;
  protected batchDate = '';
  protected key = '';
  protected periodStart = '';
  protected periodEnd = '';

  private fdaId = '';

  ngOnInit(): void {
    this.loadClock();
    this.loadGl();
    if (this.isAdmin()) { this.loadRuns(); }
  }

  protected setDate(): void {
    if (!this.clockDate) { return this.fail('clockDate', 'Pick the business date to set.'); }
    const current = this.clock()?.businessDate;
    if (current && this.clockDate <= current) {
      return this.fail('clockDate', `Pick a date after ${current}. The business date can only move forward.`);
    }
    const to = this.clockDate;
    this.act(() => this.fd.setBusinessDate(to), `Moved to ${to} 00:00:00; end of day ran for every day before it.`, () => this.afterClock());
  }

  protected advance(): void {
    const days = Number(this.days);
    if (!Number.isInteger(days) || days < 1) { return this.fail('days', 'Enter a whole number of days, 1 or more.'); }
    this.act(() => this.fd.advanceBusinessDate(days), `Moved forward ${days} day${days === 1 ? '' : 's'} to 00:00:00; end of day ran for every day passed.`, () => this.afterClock());
  }

  protected runEod(): void {
    this.act(() => this.fd.runEndOfDay(), 'End of day finished; the next day has started at 00:00:00.', () => this.afterClock());
  }

  protected runJob(job: string): void {
    if (!this.batchDate) { return this.fail('batchDate', 'Pick the business date for the batch run.'); }
    this.act(() => this.fd.runBatch(job, this.batchDate), `${job} batch finished.`, () => { this.loadRuns(); this.loadClock(); });
  }

  protected lookup(): void {
    const key = this.key.trim();
    if (!key) { return this.fail('key', 'Enter an account number or FDA_ID.'); }
    this.errors.set({});
    this.error.set('');
    this.notice.set('');
    this.busy.set(true);
    if (UUID.test(key)) {
      this.fd.getAccount(key).subscribe({ next: a => this.show(a), error: e => this.failure(e) });
      return;
    }
    this.fd.listAccounts(key, 0, 1).subscribe({
      next: page => {
        const row = page.content[0];
        if (!row) { this.busy.set(false); return this.fail('key', `No fixed deposit with number ${key}.`); }
        this.fd.getAccount(row.fdaId).subscribe({ next: a => this.show(a), error: e => this.failure(e) });
      },
      error: e => this.failure(e),
    });
  }

  protected calculate(): void {
    const account = this.account();
    if (!account) { return; }
    this.errors.set({});
    if (!this.periodStart) { return this.fail('start', 'Pick the start date.'); }
    if (!this.periodEnd) { return this.fail('end', 'Pick the end date.'); }
    if (this.periodEnd < this.periodStart) { return this.fail('end', 'The end date must be on or after the start date.'); }
    this.busy.set(true);
    this.fd.interestPreview(account.fdaId, this.periodStart, this.periodEnd).subscribe({
      next: p => { this.previewResult.set(p); this.busy.set(false); },
      error: e => this.failure(e),
    });
  }

  private show(account: FdAccount): void {
    this.fdaId = account.fdaId;
    this.account.set(account);
    this.previewResult.set(null);
    this.periodStart = account.lastCaptlzDt || account.valueDt;
    this.periodEnd = account.matDt;
    this.busy.set(false);
  }

  private act<T>(call: () => Observable<T>, done: string, after: () => void): void {
    this.busy.set(true);
    this.error.set('');
    this.notice.set('');
    this.errors.set({});
    call().subscribe({
      next: () => { this.busy.set(false); this.notice.set(done); after(); },
      error: e => this.failure(e),
    });
  }

  private afterClock(): void { this.loadClock(); this.loadRuns(); }

  private loadClock(): void {
    this.fd.businessClock().subscribe({
      next: c => {
        this.clock.set(c);
        setBusinessDateTime(c.businessDateTime);
        this.clockDate = dayAfter(c.businessDate);
        if (!this.batchDate) { this.batchDate = c.businessDate; }
      },
      error: e => this.error.set(errorMessage(e)),
    });
  }

  private loadGl(): void {
    this.fd.glAccounts().subscribe({ next: g => this.gl.set(g), error: e => this.error.set(errorMessage(e)) });
  }

  private loadRuns(): void {
    forkJoin([this.fd.batchRuns('ACCRUAL'), this.fd.batchRuns('MATURITY')]).subscribe({
      next: ([accrual, maturity]) => this.runs.set([...accrual, ...maturity]
        .sort((a, b) => b.fdjbId - a.fdjbId).slice(0, 25)),
      error: e => this.error.set(errorMessage(e)),
    });
  }

  private fail(field: string, message: string): void {
    this.errors.set({ [field]: message });
  }

  private failure(e: unknown): void {
    this.busy.set(false);
    this.error.set(errorMessage(e));
  }
}
