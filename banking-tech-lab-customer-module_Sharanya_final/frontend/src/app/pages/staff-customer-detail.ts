import { inLanguage } from '../core/i18n';
import { Component, computed, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { ChildRequest, Classification, CustomerCategory, CustomerProfile } from '../core/models';
import { errorMessage, today } from '../core/errors';
import { formatError, formatHint } from '../core/id-format';
import { ProfileView, RemoveEvent } from '../components/profile-view';
import { SavingsPanel } from '../components/savings-panel';
import { ChangeOtpDialog } from '../components/change-otp-dialog';
import { ConfirmDialog } from '../components/confirm-dialog';

/** otp: changes need the customer's emailed one-time code (internal identification is bank-only data). */
interface SectionDef { title: string; path: string; type: string; dated: boolean; field: 'value' | 'idItem'; otp: boolean; }

const SECTIONS: SectionDef[] = [
  { title: 'Name', path: 'names', type: 'NAME_TYPE', dated: false, field: 'value', otp: true },
  { title: 'Address', path: 'addresses', type: 'ADDRESS_TYPE', dated: false, field: 'value', otp: true },
  { title: 'Contact', path: 'contacts', type: 'CONTACT_TYPE', dated: true, field: 'value', otp: true },
  { title: 'KYC document', path: 'proof-of-id', type: 'ID_DOC_TYPE', dated: true, field: 'value', otp: true },
  { title: 'Internal identification', path: 'identification', type: 'IDENTIFICATION_TYPE', dated: false, field: 'idItem', otp: false }
];

/**
 * Officer / admin view of one customer: verify KYC, set status and category, add or remove records, reveal masked PII.
 * Changes to the customer's names, contacts, addresses and KYC documents are confirmed in a popup with the code
 * emailed to the customer (the officer asks the customer for it).
 */
@Component({
  selector: 'app-staff-customer-detail',
  imports: [FormsModule, RouterLink, ProfileView, SavingsPanel, ChangeOtpDialog, ConfirmDialog],
  template: `
    <div class="spread">
      <div><a routerLink="/staff/customers">&larr; All customers</a><h1>Customer {{ custId }}</h1></div>
      <div class="row">
        <button class="btn ghost small" (click)="toggleUnmask()">{{ unmask() ? 'Hide sensitive data' : 'Reveal sensitive data' }}</button>
        @if (auth.role() === 'ADMIN') { <button class="btn danger small" (click)="remove()">Delete customer</button> }
      </div>
    </div>
    @if (unmask()) { <div class="alert warn">Sensitive values are shown unmasked. This access is logged against your username.</div> }
    @if (error()) { <div class="alert error">{{ error() }}</div> }
    @if (message()) { <div class="alert ok">{{ message() }}</div> }

    @if (profile(); as p) {
      <div class="card">
        <h2>Verification &amp; status</h2>
        @if (p.status === 'PENDING') {
          <div class="alert info">Awaiting KYC verification. Check the documents below, set the category, then activate.</div>
        }
        @if ((p.status === 'SUSPENDED' || p.status === 'CLOSED') && p.statusReason) {
          <p class="hint">Reason: {{ p.statusReason }}</p>
        }
        <div class="grid">
          <div class="field"><label>Status</label>
            <select [(ngModel)]="editStatus">
              <option value="PENDING">PENDING</option><option value="ACTIVE">ACTIVE</option>
              <option value="SUSPENDED">SUSPENDED</option><option value="CLOSED">CLOSED</option>
            </select></div>
          <div class="field"><label>Category</label>
            <select [(ngModel)]="editCategory">
              @for (c of categories(); track c.code) { <option [value]="c.code">{{ c.name }} (+{{ c.rateAdjustment }}%)</option> }
            </select></div>
        </div>
        <div class="row">
          <button class="btn" [disabled]="busy()" (click)="save()">Save changes</button>
          @if (p.status === 'PENDING') {
            <button class="btn" style="background:var(--ok)" [disabled]="busy()" (click)="activate()">Verify &amp; activate</button>
          }
        </div>
        <p class="hint">Every change inserts a new version of the customer record; previous versions are retained for audit.</p>
      </div>

      <app-profile-view [profile]="p" [canDelete]="true" [showIdentifications]="true" (remove)="removeRecord($event)" />

      <app-savings-panel [custId]="p.custId" />

      <div class="card">
        <h2>Add or replace a record</h2>
        <p class="sub">Adding a value for a type that already has one replaces it going forward; the old row stays in history.</p>
        <div class="grid">
          <div class="field"><label>Record</label>
            <select [(ngModel)]="newSection" (ngModelChange)="onSectionChange()">
              @for (s of sections; track s.path) { <option [ngValue]="s">{{ s.title }}</option> }
            </select></div>
          <div class="field"><label>Type</label>
            <select [(ngModel)]="newTypeId">
              @for (c of typesForSection(); track c.id) { <option [ngValue]="c.id">{{ c.value }}</option> }
            </select></div>
          <div class="field"><label>Value</label><input [(ngModel)]="newValue" (ngModelChange)="valueError = ''" [class.invalid]="valueMissing || valueError">
            @if (valueMissing) { <div class="err-text">Enter a value for this record</div> }
            @else if (valueError) { <div class="err-text">{{ valueError }}</div> }
            @if (selectedTypeHint(); as h) { <div class="hint">{{ h }}</div> }</div>
          @if (newSection.path === 'proof-of-id') {
            <div class="field"><label>Expiry date</label><input type="date" [(ngModel)]="newEndDate">
              <div class="hint">Leave blank if the document never expires (stored as 9999-12-31). The same ID number cannot belong to two customers.</div></div>
          }
        </div>
        <button class="btn small" [disabled]="busy()" (click)="addRecord(p.custId)">Add record</button>
        @if (newSection.otp) {
          <p class="hint">The customer receives a one-time code by email to confirm this change; ask them for it.</p>
        }
      </div>
    }
    <app-change-otp-dialog />
    <app-confirm-dialog />
  `
})
export class StaffCustomerDetailPage {
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly auth = inject(AuthService);
  protected readonly custId = inject(ActivatedRoute).snapshot.paramMap.get('custId') ?? '';
  private readonly otp = viewChild.required(ChangeOtpDialog);
  private readonly confirmDialog = viewChild.required(ConfirmDialog);

  protected readonly profile = signal<CustomerProfile | null>(null);
  protected readonly categories = signal<CustomerCategory[]>([]);
  protected readonly classes = signal<Classification[]>([]);
  protected readonly unmask = signal(false);
  protected readonly error = signal('');
  protected readonly message = signal('');
  protected readonly busy = signal(false);
  protected readonly sections = SECTIONS;
  protected editStatus = 'PENDING';
  protected editCategory = 'REGULAR';
  protected newSection: SectionDef = SECTIONS[0];
  protected newTypeId = 0;
  protected newValue = '';
  protected newEndDate = '';
  protected readonly typesForSection = computed(() => this.classes().filter(c => c.type === this.sectionTypeSignal()));
  private readonly sectionTypeSignal = signal(SECTIONS[0].type);

  constructor() {
    this.load();
    this.api.categories().subscribe(c => this.categories.set(c));
    this.api.classifications().subscribe(c => { this.classes.set(c); this.onSectionChange(); });
  }

  private load(): void {
    this.api.getCustomer(this.custId, this.unmask()).subscribe({
      next: p => { this.profile.set(p); this.editStatus = p.status; this.editCategory = p.custCategoryCode ?? 'REGULAR'; },
      error: e => this.error.set(errorMessage(e))
    });
  }

  /** "CUST00000007 (Asha Rao)": how the pop-ups name the customer. */
  private who(): string {
    const p = this.profile();
    return p ? `${p.custId} (${p.fullName})` : this.custId;
  }

  /** Revealing needs a confirmation (the server still records who viewed it); hiding again doesn't. */
  protected async toggleUnmask(): Promise<void> {
    if (!this.unmask()) {
      const ok = await this.confirmDialog().confirm({
        title: 'Reveal sensitive data?',
        message: `Show the full ID numbers and contact details of customer ${this.who()}? Your username is recorded as having viewed them.`,
        confirmLabel: 'Reveal'
      });
      if (ok === null) return;
    }
    this.unmask.update(v => !v);
    this.load();
  }

  protected onSectionChange(): void {
    this.sectionTypeSignal.set(this.newSection.type);
    this.newTypeId = this.classes().find(c => c.type === this.newSection.type)?.id ?? 0;
  }

  private run(action: () => import('rxjs').Observable<unknown>, ok: string, after?: () => void): void {
    this.busy.set(true);
    this.error.set('');
    this.message.set('');
    action().subscribe({
      next: () => { this.message.set(ok); this.busy.set(false); after?.(); this.load(); },
      error: e => { this.error.set(errorMessage(e)); this.busy.set(false); }
    });
  }

  /** Status changes use a named confirmation without collecting a reason. */
  protected async save(): Promise<void> {
    const changing = this.editStatus !== this.profile()?.status;
    if (changing && (this.editStatus === 'SUSPENDED' || this.editStatus === 'CLOSED')) {
      const suspend = this.editStatus === 'SUSPENDED';
      const reason = await this.confirmDialog().confirm({
        title: suspend ? 'Suspend this customer?' : 'Close this customer?',
        message: suspend
          ? `Suspend customer ${this.who()}? They can't use their accounts until they are made active again.`
          : `Close customer ${this.who()}? Their profile is closed for good.`,
        confirmLabel: suspend ? 'Suspend customer' : 'Close customer',
        danger: true
      });
      if (reason === null) return;
    }
    this.run(() => this.api.updateCustomer(this.custId, { status: this.editStatus, custCategoryCode: this.editCategory }),
      'Customer updated.');
  }

  protected activate(): void {
    this.editStatus = 'ACTIVE';
    this.save();
  }

  protected valueMissing = false;
  protected valueError = '';

  /** The chosen type's value, e.g. AADHAAR or MOBILE, which decides the format rule. */
  private selectedTypeValue(): string | undefined {
    return this.classes().find(c => c.id === this.newTypeId)?.value;
  }

  protected selectedTypeHint(): string { return formatHint(this.selectedTypeValue()); }

  protected addRecord(custId: string): void {
    this.valueMissing = !this.newValue.trim();
    if (this.valueMissing) { return; }
    this.valueError = formatError(this.selectedTypeValue(), this.newValue) ?? '';
    if (this.valueError) { return; }
    const s = this.newSection;
    const body: ChildRequest = { classificationId: this.newTypeId, effectiveDate: today() };
    body[s.field] = this.newValue.trim();
    if (s.dated) { body.startDate = today(); }
    if (s.path === 'proof-of-id' && this.newEndDate) { body.endDate = this.newEndDate; }
    const reset = () => { this.newValue = ''; this.newEndDate = ''; };
    if (!s.otp) {
      this.run(() => this.api.addRecord(custId, s.path, body), `${s.title} saved.`, reset);
      return;
    }
    const newEmail = s.path === 'contacts' && this.selectedTypeValue() === 'EMAIL' ? body.value ?? null : null;
    this.confirmed(custId, newEmail, t => this.api.addRecord(custId, s.path, body, t), `${s.title} saved.`, reset);
  }

  protected removeRecord(e: RemoveEvent): void {
    if (!confirm(inLanguage('Remove this record? A deletion marker is inserted and the history is kept.'))) { return; }
    if (e.path === 'identification') {
      this.run(() => this.api.deleteRecord(this.custId, e.path, e.id), 'Record removed.');
      return;
    }
    this.confirmed(this.custId, null, t => this.api.deleteRecord(this.custId, e.path, e.id, t), 'Record removed.');
  }

  /** Like run(), but the change is confirmed first in the OTP popup with the code emailed to the customer. */
  private confirmed(custId: string, newEmail: string | null, save: (token: string) => import('rxjs').Observable<unknown>,
                    ok: string, after?: () => void): void {
    this.busy.set(true);
    this.error.set('');
    this.message.set('');
    this.otp().confirm({ custId, newEmail, save })
      .then(saved => {
        this.busy.set(false);
        if (saved) { this.message.set(ok); after?.(); this.load(); }
      })
      .catch(e => { this.error.set(errorMessage(e)); this.busy.set(false); });
  }

  protected async remove(): Promise<void> {
    const ok = await this.confirmDialog().confirm({
      title: 'Delete this customer?',
      message: `Delete customer ${this.who()}? This hides the customer from all lists.`,
      confirmLabel: 'Delete customer',
      danger: true
    });
    if (ok === null) { return; }
    this.api.deleteCustomer(this.custId).subscribe({
      next: () => void this.router.navigateByUrl('/staff/customers'),
      error: e => this.error.set(errorMessage(e))
    });
  }
}
