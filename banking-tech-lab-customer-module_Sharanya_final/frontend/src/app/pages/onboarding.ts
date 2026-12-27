import { Component, computed, inject, signal } from '@angular/core';
import { FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { ApiService } from '../core/api.service';
import { Classification } from '../core/models';
import { errorMessage, maskLast4, today } from '../core/errors';
import { CountryService } from '../core/countries';
import { FieldErrorComponent } from '../core/field-error';
import { formatHint, idFormatValidator } from '../core/id-format';
import { adultOn, isMinor } from '../core/minor';

/** Customer self-onboarding wizard: personal, address, contact, KYC document, review. Submitted in ONE request. */
@Component({
  selector: 'app-onboarding',
  imports: [ReactiveFormsModule, FieldErrorComponent],
  template: `
    <h1>Complete your profile</h1>
    <p class="sub">This is your KYC. A bank officer reviews it before you can open a fixed deposit.</p>

    <div class="row" style="margin-bottom:14px">
      <button type="button" class="btn small" [class.ghost]="mode() !== 'new'" (click)="mode.set('new')">New customer</button>
      <button type="button" class="btn small" [class.ghost]="mode() !== 'link'" (click)="mode.set('link')">The bank gave me a customer ID</button>
    </div>

    @if (mode() === 'link') {
      @if (error()) { <div class="alert error">{{ error() }}</div> }
      <form class="card" [formGroup]="linkForm" (ngSubmit)="link()">
        <h2>Link your existing customer profile</h2>
        <p class="sub">If a bank officer already created your profile, enter your customer ID and confirm who you are.
          You will keep one single customer record.</p>
        <div class="alert info">The email address and mobile number you registered with must be the same ones the bank has on record for you.</div>
        <div class="grid">
          <div class="field"><label>Customer ID *</label><input formControlName="custId" placeholder="CUST00000042">
            <app-field-error [control]="linkForm.controls.custId" [messages]="{ required: 'Enter your customer ID' }" /></div>
          <div class="field"><label>Date of birth *</label><input type="date" formControlName="dateOfBirth" [max]="todayStr">
            <app-field-error [control]="linkForm.controls.dateOfBirth" [messages]="{ required: 'Enter your date of birth' }" /></div>
          <div class="field"><label>Mobile number or ID document number *</label><input formControlName="verification">
            <div class="hint">A value you gave the bank, for example the mobile number or Aadhaar/PAN on your KYC.</div>
            <app-field-error [control]="linkForm.controls.verification" [messages]="{ required: 'Enter the value the bank has for you' }" /></div>
        </div>
        <button class="btn" [disabled]="linkForm.invalid || loading()">{{ loading() ? 'Checking…' : 'Link my profile' }}</button>
      </form>
    } @else {
    <div class="steps">
      @for (s of steps; track s; let i = $index) {
        <div class="s" [class.on]="i === step()" [class.done]="i < step()">{{ i + 1 }}. {{ s }}</div>
      }
    </div>
    @if (error()) { <div class="alert error">{{ error() }}</div> }

    <form [formGroup]="form" class="card">
      @switch (step()) {
        @case (0) {
          <div formGroupName="personal" class="grid">
            <div class="field"><label>First name *</label><input formControlName="firstName" [class.invalid]="bad('personal','firstName')">
              <app-field-error [control]="form.controls.personal.controls.firstName" [messages]="{ required: 'Enter your first name' }" /></div>
            <div class="field"><label>Middle name</label><input formControlName="middleName"></div>
            <div class="field"><label>Last name *</label><input formControlName="lastName" [class.invalid]="bad('personal','lastName')">
              <app-field-error [control]="form.controls.personal.controls.lastName" [messages]="{ required: 'Enter your last name' }" /></div>
            <div class="field"><label>Date of birth *</label><input type="date" formControlName="dateOfBirth" [max]="todayStr" [class.invalid]="bad('personal','dateOfBirth')">
              <app-field-error [control]="form.controls.personal.controls.dateOfBirth" [messages]="{ required: 'Enter your date of birth' }" />
              @if (minor()) { <div class="hint">Minor account: operated by a parent or guardian until {{ adultDate() }}.</div> }</div>
            <div class="field"><label>Gender *</label>
              <select formControlName="gender" [class.invalid]="bad('personal','gender')">
                <option value="">Select…</option><option value="MALE">Male</option><option value="FEMALE">Female</option><option value="OTHER">Other</option>
              </select>
              <app-field-error [control]="form.controls.personal.controls.gender" [messages]="{ required: 'Choose your gender' }" /></div>
            <div class="field"><label>Preferred language</label><input formControlName="preferredLanguage"></div>
            <div class="field"><label>Country of origin *</label>
              <input formControlName="countryOfOrigin" list="country-list" autocomplete="off" placeholder="Start typing…"
                     [class.invalid]="bad('personal','countryOfOrigin')">
              <app-field-error [control]="form.controls.personal.controls.countryOfOrigin" [messages]="{ required: 'Enter your country of origin', country: 'Pick a country from the list' }" />
              <datalist id="country-list">@for (c of countries.list(); track c.name) { <option [value]="c.name"></option> }</datalist>
              <div class="hint">
                @if (currency(); as ccy) { Your accounts will be held in {{ ccy }}. } @else { Pick a country from the list. }
              </div></div>
          </div>
          <label class="row" style="margin-top:6px">
            <input type="checkbox" formControlName="openSavings" style="width:auto">
            Open a savings account with my profile
          </label>
        }
        @case (1) {
          <div formGroupName="address">
            <div class="field"><label>Permanent address *</label>
              <textarea rows="3" formControlName="permanent" [class.invalid]="bad('address','permanent')"></textarea>
              <app-field-error [control]="form.controls.address.controls.permanent" [messages]="{ required: 'Enter your permanent address', minlength: 'Enter a full address (at least 5 characters)' }" /></div>
            <div class="field"><label>Current address (if different)</label><textarea rows="3" formControlName="current"></textarea></div>
          </div>
        }
        @case (2) {
          <div formGroupName="contact" class="grid two">
            <div class="field"><label>Mobile number *</label><input formControlName="mobile" inputmode="tel" [class.invalid]="bad('contact','mobile')">
              <app-field-error [control]="form.controls.contact.controls.mobile" [messages]="{ required: 'Enter your mobile number', pattern: 'Enter 10 to 15 digits, with an optional leading +' }" />
              <div class="hint">10 to 15 digits, optional leading +</div></div>
            <div class="field"><label>Email *</label><input type="email" formControlName="email" [class.invalid]="bad('contact','email')">
              <app-field-error [control]="form.controls.contact.controls.email" [messages]="{ required: 'Enter your email address', email: 'Enter a valid email address, such as name@example.com' }" /></div>
          </div>
        }
        @case (3) {
          <div formGroupName="kyc" class="grid two">
            <div class="field"><label>Document type *</label>
              <select formControlName="docType">
                @for (c of docTypes(); track c.id) { <option [value]="c.value">{{ c.value }}</option> }
              </select></div>
            <div class="field"><label>Document number *</label><input formControlName="docNumber" [class.invalid]="bad('kyc','docNumber')">
              <app-field-error [control]="form.controls.kyc.controls.docNumber" [messages]="{ required: 'Enter your document number' }" />
              <div class="hint">{{ docHint() || 'Enter the number exactly as printed on the document' }}</div></div>
          </div>
          <div class="alert info">Your document number is stored securely and is always shown masked afterwards.</div>
        }
        @case (4) {
          <h2>Review</h2>
          <dl class="facts">
            <div><dt>Name</dt><dd>{{ fullName() }}</dd></div>
            <div><dt>Date of birth</dt><dd>{{ form.controls.personal.controls.dateOfBirth.value }}</dd></div>
            <div><dt>Gender</dt><dd>{{ form.controls.personal.controls.gender.value }}</dd></div>
            <div><dt>Country of origin</dt><dd>{{ form.controls.personal.controls.countryOfOrigin.value }} ({{ currency() }})</dd></div>
            <div><dt>Savings account</dt><dd>{{ form.controls.personal.controls.openSavings.value ? 'Open one in ' + currency() : 'Not now' }}</dd></div>
            <div><dt>Permanent address</dt><dd>{{ form.controls.address.controls.permanent.value }}</dd></div>
            <div><dt>Mobile</dt><dd>{{ form.controls.contact.controls.mobile.value }}</dd></div>
            <div><dt>Email</dt><dd>{{ form.controls.contact.controls.email.value }}</dd></div>
            <div><dt>KYC document</dt><dd>{{ form.controls.kyc.controls.docType.value }} {{ maskedDoc() }}</dd></div>
          </dl>
        }
      }

      <div class="spread" style="margin-top:18px">
        <button type="button" class="btn ghost" [disabled]="step() === 0 || loading()" (click)="back()">Back</button>
        @if (step() < steps.length - 1) {
          <button type="button" class="btn" (click)="next()">Continue</button>
        } @else {
          <button type="button" class="btn" [disabled]="loading()" (click)="submit()">{{ loading() ? 'Submitting…' : 'Submit for verification' }}</button>
        }
      </div>
    </form>
    }
  `
})
export class OnboardingPage {
  private readonly fb = inject(FormBuilder);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly countries = inject(CountryService);

  protected readonly steps = ['Personal', 'Address', 'Contact', 'KYC document', 'Review'];
  /** Opens on the path chosen at registration (?mode=link for a customer the bank already created). */
  protected readonly mode = signal<'new' | 'link'>(
    inject(ActivatedRoute).snapshot.queryParamMap.get('mode') === 'link' ? 'link' : 'new');
  protected readonly step = signal(0);
  protected readonly loading = signal(false);
  protected readonly error = signal('');
  protected readonly classes = signal<Classification[]>([]);
  protected readonly todayStr = today();
  protected readonly docTypes = computed(() => this.classes().filter(c => c.type === 'ID_DOC_TYPE'));

  protected readonly form = this.fb.nonNullable.group({
    personal: this.fb.nonNullable.group({
      firstName: ['', Validators.required],
      middleName: [''],
      lastName: ['', Validators.required],
      dateOfBirth: ['', Validators.required],
      gender: ['', Validators.required],
      preferredLanguage: ['English'],
      countryOfOrigin: ['India', [Validators.required, this.countries.validator()]],
      openSavings: [true]
    }),
    address: this.fb.nonNullable.group({
      permanent: ['', [Validators.required, Validators.minLength(5)]],
      current: ['']
    }),
    contact: this.fb.nonNullable.group({
      mobile: ['', [Validators.required, Validators.pattern(/^\+?\d{10,15}$/)]],
      email: ['', [Validators.required, Validators.email]]
    }),
    kyc: this.fb.nonNullable.group({
      docType: ['AADHAAR', Validators.required],
      docNumber: ['', [Validators.required, idFormatValidator('docType')]]
    })
  });

  protected readonly linkForm = this.fb.nonNullable.group({
    custId: ['', Validators.required],
    dateOfBirth: ['', Validators.required],
    verification: ['', Validators.required]
  });

  constructor() {
    // someone who already has a profile has nothing to onboard
    this.api.me().subscribe({ next: me => { if (me.custId) { void this.router.navigateByUrl('/profile'); } } });
    this.api.classifications().subscribe({ next: c => this.classes.set(c), error: e => this.error.set(errorMessage(e)) });
    this.countries.load();
    this.form.controls.personal.controls.countryOfOrigin.valueChanges.subscribe(v => this.country.set(v));
    // the number's format depends on the document type
    this.form.controls.kyc.controls.docType.valueChanges.subscribe(() => this.form.controls.kyc.controls.docNumber.updateValueAndValidity());
  }

  private readonly country = signal('India');
  protected readonly currency = computed(() => this.countries.find(this.country())?.currencyCode ?? '');

  protected bad(group: 'personal' | 'address' | 'contact' | 'kyc', control: string): boolean {
    const c = (this.form.controls[group] as FormGroup).get(control);
    return !!c && c.touched && c.dirty && c.invalid;
  }

  protected fullName(): string {
    const p = this.form.controls.personal.getRawValue();
    return [p.firstName, p.middleName, p.lastName].filter(Boolean).join(' ');
  }

  protected maskedDoc(): string { return maskLast4(this.form.controls.kyc.controls.docNumber.value); }

  protected docHint(): string { return formatHint(this.form.controls.kyc.controls.docType.value); }

  protected minor(): boolean { return isMinor(this.form.controls.personal.controls.dateOfBirth.value); }
  protected adultDate(): string | null { return adultOn(this.form.controls.personal.controls.dateOfBirth.value); }

  protected next(): void {
    const keys = ['personal', 'address', 'contact', 'kyc'] as const;
    const group = this.form.controls[keys[this.step()]];
    // pressing Next shows every error of this step, including fields not touched yet
    group.markAllAsTouched();
    group.markAllAsDirty();
    if (group.invalid) { return; }
    this.error.set('');
    this.step.update(s => s + 1);
  }

  protected link(): void {
    if (this.linkForm.invalid) { return; }
    this.loading.set(true);
    this.error.set('');
    this.api.linkCustomer(this.linkForm.getRawValue()).subscribe({
      next: () => void this.router.navigateByUrl('/profile'),
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); }
    });
  }

  protected back(): void { this.step.update(s => Math.max(0, s - 1)); }

  protected submit(): void {
    const id = (type: string, value: string) => this.classes().find(c => c.type === type && c.value === value)?.id;
    const v = this.form.getRawValue();
    const date = today();

    const names = [['FIRST', v.personal.firstName], ['MIDDLE', v.personal.middleName], ['LAST', v.personal.lastName]]
      .filter(([, val]) => !!val.trim())
      .map(([t, val]) => ({ classificationId: id('NAME_TYPE', t), value: val.trim() }));
    const addresses = [['PERMANENT', v.address.permanent], ['CURRENT', v.address.current]]
      .filter(([, val]) => !!val.trim())
      .map(([t, val]) => ({ classificationId: id('ADDRESS_TYPE', t), value: val.trim() }));
    const contacts = [['MOBILE', v.contact.mobile], ['EMAIL', v.contact.email]]
      .map(([t, val]) => ({ classificationId: id('CONTACT_TYPE', t), value: val.trim(), startDate: date }));
    const proofOfIds = [{ classificationId: id('ID_DOC_TYPE', v.kyc.docType), value: v.kyc.docNumber.trim(), startDate: date, effectiveDate: date }];

    const missing = [...names, ...addresses, ...contacts, ...proofOfIds].some(r => r.classificationId === undefined);
    if (missing) { this.error.set('Reference data is not loaded yet. Please try again.'); return; }

    this.loading.set(true);
    this.error.set('');
    this.api.onboard({
      fullName: this.fullName(),
      dateOfBirth: v.personal.dateOfBirth,
      gender: v.personal.gender,
      preferredLanguage: v.personal.preferredLanguage,
      countryOfOrigin: this.countries.find(v.personal.countryOfOrigin)?.name ?? v.personal.countryOfOrigin,
      names, addresses, contacts, proofOfIds
    }).subscribe({
      next: () => {
        if (!v.personal.openSavings) { void this.router.navigateByUrl('/profile'); return; }
        // The profile is saved either way; if the account can't be opened now, My accounts says why and lets them retry.
        this.api.openSavings().subscribe({
          next: () => void this.router.navigateByUrl('/accounts'),
          error: () => void this.router.navigateByUrl('/accounts')
        });
      },
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); }
    });
  }
}
