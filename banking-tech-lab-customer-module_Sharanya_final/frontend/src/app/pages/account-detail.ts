import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { FdApi } from '../core/fd-api.service';
import { FdAccount, FdTransaction, WithdrawalQuote, WithdrawalResult } from '../core/fd.models';
import { errorMessage } from '../core/errors';

/**
 * One FD account. Anyone who may see it can read it and its transactions. A customer (or staff) can
 * withdraw in two steps: check the amount, then confirm it. Renewal is open to the customer and to staff; neither needs approval.
 */
@Component({
  selector: 'app-account-detail',
  imports: [FormsModule, RouterLink, DatePipe, DecimalPipe],
  template: `
    <p><a routerLink="/fd" class="muted">← Back to fixed deposits</a></p>

    @if (error()) { <div class="alert error">{{ error() }}</div> }

    @if (account(); as a) {
      <div class="spread">
        <div>
          <h1 class="mono">{{ a.acctNum }}</h1>
          <p class="sub" style="margin:0">{{ a.prdNameSnap }} · {{ a.custNameSnap }}</p>
        </div>
        <span class="chip {{ a.status }}">{{ a.status }}</span>
      </div>

      @if (notice(); as n) { <div class="alert ok" style="margin-top:16px">{{ n }}</div> }

      <div class="card" style="margin-top:18px">
        <dl class="facts">
          <div><dt>Principal</dt><dd>{{ a.principalAmt | number:'1.2-2' }} {{ a.currencyCode }}</dd></div>
          <div><dt>Current balance</dt><dd>{{ a.principalBal | number:'1.2-2' }} {{ a.currencyCode }}</dd></div>
          <div><dt>Interest rate</dt><dd>{{ a.intRt | number:'1.2-2' }}%</dd></div>
          <div><dt>Tenure</dt><dd>{{ a.tenureMonths }} months</dd></div>
          <div><dt>Opened</dt><dd>{{ a.openDt | date:'d MMM y' }}</dd></div>
          <div><dt>Matures</dt><dd>{{ a.matDt | date:'d MMM y' }}</dd></div>
          <div><dt>Maturity amount</dt><dd>{{ a.matAmt | number:'1.2-2' }}</dd></div>
          <div><dt>At maturity</dt><dd>{{ label(a.matInstruction) }}</dd></div>
          <div><dt>Interest type</dt><dd>{{ label(a.interestType) }}{{ a.compoundFreq ? ' · ' + label(a.compoundFreq) : '' }}</dd></div>
        </dl>
      </div>

      @if (canWithdraw() && a.status === 'ACTIVE') {
        <div class="card">
          <h2>Withdraw early</h2>
          @if (!quote()) {
            <p class="muted">Check what you would receive. Nothing is withdrawn until you confirm.</p>
            <button class="btn" [disabled]="busy()" (click)="checkQuote()">Check withdrawal</button>
          } @else {
            <dl class="facts">
              <div><dt>Interest earned so far</dt><dd>{{ quote()!.interestEarned | number:'1.2-2' }}</dd></div>
              <div><dt>Penalty</dt><dd>{{ quote()!.penaltyApplied | number:'1.2-2' }}</dd></div>
              <div><dt>You receive</dt><dd class="big">{{ quote()!.withdrawalAmount | number:'1.2-2' }}</dd></div>
            </dl>
            <div class="field" style="margin-top:16px">
              <label for="remarks">Reason (optional)</label>
              <input id="remarks" [(ngModel)]="remarks" maxlength="255" placeholder="e.g. Need funds for a family event">
            </div>
            <div class="row">
              <button class="btn danger" [disabled]="busy()" (click)="confirmWithdraw()">{{ busy() ? 'Withdrawing…' : 'Confirm withdrawal' }}</button>
              <button class="btn ghost" [disabled]="busy()" (click)="quote.set(null)">Cancel</button>
            </div>
          }
        </div>
      }

      @if (a.status === 'ACTIVE') {
        <div class="card">
          <h2>Renew at maturity</h2>
          <p class="muted">Renews the deposit for a new term. Leave the tenure empty to keep the same term.</p>
          <div class="row">
            <input style="max-width:180px" type="number" min="1" placeholder="Tenure (months)" [(ngModel)]="renewTenure">
            <button class="btn" [disabled]="busy()" (click)="renew()">Renew</button>
          </div>
        </div>
      }

      <div class="card">
        <h2>Transactions</h2>
        @if (txns().length === 0) {
          <p class="muted">No transactions yet.</p>
        } @else {
          <table>
            <thead><tr><th>Date</th><th>Type</th><th class="num">Amount</th><th class="num">Balance after</th><th>Remarks</th></tr></thead>
            <tbody>
              @for (t of txns(); track t.fdtId) {
                <tr>
                  <td>{{ t.txnDt | date:'d MMM y' }}</td>
                  <td>{{ label(t.txnType) }}</td>
                  <td class="num">{{ t.drCr === 'D' ? '−' : '+' }}{{ t.amt | number:'1.2-2' }}</td>
                  <td class="num">{{ t.balAfter | number:'1.2-2' }}</td>
                  <td class="muted">{{ t.remarks ?? '' }}</td>
                </tr>
              }
            </tbody>
          </table>
        }
      </div>
    } @else if (!error()) {
      <p class="muted">Loading account…</p>
    }
  `,
  styles: [`
`],
})
export class AccountDetailPage implements OnInit {
  private readonly fd = inject(FdApi);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);

  protected readonly account = signal<FdAccount | null>(null);
  protected readonly txns = signal<FdTransaction[]>([]);
  protected readonly quote = signal<WithdrawalQuote | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly notice = signal('');
  protected remarks = '';
  protected renewTenure: number | null = null;

  protected readonly isStaff = computed(() => this.auth.role() !== 'CUSTOMER');
  /** The server allows customers and staff to withdraw; the buttons follow the same roles. */
  protected readonly canWithdraw = computed(() => !!this.auth.role());

  private fdaId = '';

  ngOnInit(): void {
    this.fdaId = this.route.snapshot.paramMap.get('fdaId') ?? '';
    this.load();
  }

  private load(): void {
    this.fd.getAccount(this.fdaId).subscribe({
      next: a => this.account.set(a),
      error: e => this.error.set(errorMessage(e)),
    });
    this.fd.transactions(this.fdaId).subscribe({
      next: page => this.txns.set(page.content),
      error: e => this.error.set(errorMessage(e)),
    });
  }

  protected checkQuote(): void {
    this.busy.set(true);
    this.error.set('');
    this.notice.set('');
    this.fd.withdrawalQuote(this.fdaId).subscribe({
      next: q => { this.quote.set(q); this.busy.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.busy.set(false); },
    });
  }

  protected confirmWithdraw(): void {
    const q = this.quote();
    if (!q) { return; }
    this.busy.set(true);
    this.error.set('');
    this.fd.withdraw(this.fdaId, q, this.remarks.trim()).subscribe({
      next: (r: WithdrawalResult) => {
        this.quote.set(null);
        this.remarks = '';
        this.notice.set(`${r.message ?? 'Withdrawal complete.'} You received ${r.withdrawalAmount.toFixed(2)}.`);
        this.account.set(r.account);
        this.busy.set(false);
        this.load();
      },
      error: e => {
        // A stale quote is rejected by the server, so ask for a fresh one rather than retrying the old figure.
        this.quote.set(null);
        this.error.set(errorMessage(e));
        this.busy.set(false);
      },
    });
  }

  protected renew(): void {
    this.busy.set(true);
    this.error.set('');
    this.notice.set('');
    this.fd.renew(this.fdaId, this.renewTenure).subscribe({
      next: a => {
        this.busy.set(false);
        this.renewTenure = null;
        this.notice.set(`Renewed as account ${a.acctNum}.`);
      },
      error: e => { this.error.set(errorMessage(e)); this.busy.set(false); },
    });
  }

  /** Turns MONTHLY or PAYOUT into Monthly or Payout. */
  protected label(value: string | null | undefined): string {
    if (!value) { return '-'; }
    const text = value.toLowerCase().replace(/_/g, ' ');
    return text.charAt(0).toUpperCase() + text.slice(1);
  }
}
