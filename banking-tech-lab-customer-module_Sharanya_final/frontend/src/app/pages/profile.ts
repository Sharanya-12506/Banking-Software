import { Component, computed, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { ApiService } from '../core/api.service';
import { Classification, CustomerProfile } from '../core/models';
import { errorMessage, isProfileNotFound, today } from '../core/errors';
import { ProfileView } from '../components/profile-view';
import { ChangeOtpDialog } from '../components/change-otp-dialog';

/**
 * The signed-in customer's own profile. Resolved from the JWT on the server, there is no customer id in the URL.
 * Every change is confirmed in a popup with a code emailed to the registered address (or to a new email address).
 */
@Component({
  selector: 'app-profile',
  imports: [FormsModule, ProfileView, ChangeOtpDialog],
  template: `
    <h1>My profile</h1>
    @if (error()) { <div class="alert error">{{ error() }}</div> }
    @if (message()) { <div class="alert ok">{{ message() }}</div> }

    @if (profile(); as p) {
      @if (p.status === 'PENDING') {
        <div class="alert warn"><b>Verification pending.</b> A bank officer is reviewing your KYC documents. You will be able to open
          fixed deposits as soon as your profile is activated.</div>
      } @else if (p.status === 'ACTIVE') {
        <div class="alert ok"><b>Verified.</b> Your profile is active. Fixed deposit opening is provided by the FD module.</div>
      } @else {
        <div class="alert error">Your profile status is <b>{{ p.status }}</b>. Please contact your branch.</div>
      }

      <app-profile-view [profile]="p" />

      <div class="grid two">
        <div class="card">
          <h2>Update an address</h2>
          <div class="field"><label>Type</label>
            <select [(ngModel)]="addr.classificationId">
              @for (c of addressTypes(); track c.id) { <option [ngValue]="c.id">{{ c.value }}</option> }
            </select></div>
          <div class="field"><label>Address</label><textarea rows="3" [(ngModel)]="addr.value" [class.invalid]="addrMissing"></textarea>
            @if (addrMissing) { <div class="err-text">Enter the address</div> }</div>
          <button class="btn small" [disabled]="busy()" (click)="saveAddress(p)">Save address</button>
          <p class="hint">The previous address is kept in history, not overwritten.</p>
        </div>
        <div class="card">
          <h2>Update a contact</h2>
          <div class="field"><label>Type</label>
            <select [(ngModel)]="contact.classificationId">
              @for (c of contactTypes(); track c.id) { <option [ngValue]="c.id">{{ c.value }}</option> }
            </select></div>
          <div class="field"><label>Value</label><input [(ngModel)]="contact.value" [class.invalid]="contactMissing">
            @if (contactMissing) { <div class="err-text">Enter the contact value</div> }</div>
          <button class="btn small" [disabled]="busy()" (click)="saveContact(p)">Save contact</button>
          <p class="hint">Name and KYC document changes must go through a bank officer.</p>
        </div>
      </div>
      <p class="hint">For your security, each change is confirmed with a one-time code sent to your registered email
        (a new email address gets the code itself).</p>
    }
    <app-change-otp-dialog />
  `
})
export class ProfilePage {
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  private readonly otp = viewChild.required(ChangeOtpDialog);

  protected readonly profile = signal<CustomerProfile | null>(null);
  protected readonly classes = signal<Classification[]>([]);
  protected readonly error = signal('');
  protected readonly message = signal('');
  protected readonly busy = signal(false);
  protected readonly addressTypes = computed(() => this.classes().filter(c => c.type === 'ADDRESS_TYPE'));
  protected readonly contactTypes = computed(() => this.classes().filter(c => c.type === 'CONTACT_TYPE'));
  protected addr = { classificationId: 0, value: '' };
  protected contact = { classificationId: 0, value: '' };

  constructor() {
    this.load();
    this.api.classifications().subscribe(c => {
      this.classes.set(c);
      this.addr.classificationId = c.find(x => x.type === 'ADDRESS_TYPE')?.id ?? 0;
      this.contact.classificationId = c.find(x => x.type === 'CONTACT_TYPE')?.id ?? 0;
    });
  }

  private load(): void {
    this.api.ownProfile().subscribe({
      next: p => this.profile.set(p),
      // signed in but no customer record yet: send them to onboarding
      error: e => isProfileNotFound(e) ? void this.router.navigateByUrl('/onboarding') : this.error.set(errorMessage(e))
    });
  }

  protected addrMissing = false;
  protected contactMissing = false;

  protected saveAddress(p: CustomerProfile): void {
    this.addrMissing = !this.addr.value.trim();
    if (this.addrMissing) { return; }
    this.save(p, 'addresses', { classificationId: this.addr.classificationId, value: this.addr.value.trim() }, () => (this.addr.value = ''));
  }

  protected saveContact(p: CustomerProfile): void {
    this.contactMissing = !this.contact.value.trim();
    if (this.contactMissing) { return; }
    this.save(p, 'contacts', { classificationId: this.contact.classificationId, value: this.contact.value.trim(), startDate: today() },
      () => (this.contact.value = ''));
  }

  /** Opens the OTP popup; the record is saved once the code is verified. A new EMAIL gets the code itself. */
  private save(p: CustomerProfile, path: string, body: { classificationId: number; value: string; startDate?: string }, reset: () => void): void {
    this.busy.set(true);
    this.error.set('');
    this.message.set('');
    const isEmail = path === 'contacts' && this.classes().find(c => c.id === body.classificationId)?.value === 'EMAIL';
    this.otp().confirm({ custId: p.custId, newEmail: isEmail ? body.value : null, save: t => this.api.addRecord(p.custId, path, body, t) })
      .then(saved => {
        this.busy.set(false);
        if (saved) { reset(); this.message.set('Saved.'); this.load(); }
      })
      .catch(e => { this.error.set(errorMessage(e)); this.busy.set(false); });
  }
}
