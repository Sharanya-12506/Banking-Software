import { Component, computed, inject, signal, viewChild } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { ApiService } from '../core/api.service';
import { Classification, CustomerCategory } from '../core/models';
import { errorMessage, today } from '../core/errors';
import { FieldErrorComponent } from '../core/field-error';
import { CountryService } from '../core/countries';
import { formatHint, idFormatValidator } from '../core/id-format';
import { adultOn, isMinor } from '../core/minor';
import { LoginMatchResult, LoginOption } from '../core/models';
import { OtpCodeInput, otpErrorMessage } from '../components/otp-code-input';
import { ConfirmDialog } from '../components/confirm-dialog';

/** Officer-assisted onboarding (walk-in customer). The KYC is collected here; the customer stays PENDING until it is verified. */
@Component({
  selector: 'app-staff-customer-new',
  imports: [ReactiveFormsModule, FieldErrorComponent, OtpCodeInput, ConfirmDialog],
  template: `
    <h1>New customer</h1>
    <p class="sub">Creates the customer record together with their KYC. The customer stays pending until the KYC is verified and activated on the next screen. If the customer registers online later, give them their customer ID: they link it from the onboarding page, and their registration email and mobile number must match the ones entered here.</p>
    @if (error()) { <div class="alert error">{{ error() }}</div> }
    <form class="card" [formGroup]="form" (ngSubmit)="submit()">
      <div class="grid">
        <div class="field"><label>Full name *</label><input formControlName="fullName" [class.invalid]="form.controls.fullName.touched && form.controls.fullName.dirty && form.controls.fullName.invalid">
          <app-field-error [control]="form.controls.fullName" [messages]="{ required: 'Enter the full name' }" /></div>
        <div class="field"><label>Customer type *</label>
          <select formControlName="custType"><option value="INDIVIDUAL">Individual</option><option value="CORPORATE">Corporate</option></select></div>
        <div class="field"><label>Date of birth *</label><input type="date" formControlName="dateOfBirth" [max]="todayStr"
            [class.invalid]="form.controls.dateOfBirth.touched && form.controls.dateOfBirth.dirty && form.controls.dateOfBirth.invalid">
          <app-field-error [control]="form.controls.dateOfBirth" [messages]="{ required: 'Enter the date of birth' }" />
          @if (minor()) { <div class="hint">Minor account: operated by a parent or guardian until {{ adultDate() }}.</div> }</div>
        <div class="field"><label>Gender *</label>
          <select formControlName="gender" [class.invalid]="form.controls.gender.touched && form.controls.gender.dirty && form.controls.gender.invalid">
            <option value="" disabled>Select…</option><option value="MALE">Male</option><option value="FEMALE">Female</option><option value="OTHER">Other</option></select>
          <app-field-error [control]="form.controls.gender" [messages]="{ required: 'Choose male, female or other' }" /></div>
        <div class="field"><label>Preferred language</label><input formControlName="preferredLanguage"></div>
        <div class="field"><label>Country of origin</label>
          <input formControlName="countryOfOrigin" list="country-list" autocomplete="off" placeholder="Start typing…">
          <datalist id="country-list">@for (c of countries.list(); track c.name) { <option [value]="c.name"></option> }</datalist>
          <div class="hint">@if (form.controls.countryOfOrigin.invalid) { Pick a country from the list. }
            @if (countries.find(form.controls.countryOfOrigin.value); as c) { Accounts in {{ c.currencyCode }} }</div></div>
        <div class="field"><label>Category</label>
          <select formControlName="custCategoryCode">
            @for (c of categories(); track c.code) { <option [value]="c.code">{{ c.name }} (+{{ c.rateAdjustment }}%)</option> }
          </select></div>
      </div>

      <div class="field">
        <label class="check"><input type="checkbox" [checked]="linkOpen()" (change)="toggleLink($any($event.target).checked)"> Link an existing login</label>
        <div class="hint">Only when the customer already registered online and has no customer profile yet.</div>
      </div>
      @if (linkOpen()) {
        <div class="card inset">
          @if (chosen(); as login) {
            <div class="row">
              <span>Linked login: <b translate="no">{{ login.username }}</b></span>
              <button type="button" class="btn link" (click)="clearLogin()" [attr.aria-label]="'Remove login ' + login.username">Remove</button>
            </div>
            <dl class="facts">
              <div><dt>Login email</dt><dd translate="no">{{ login.email || '—' }}</dd></div>
              <div><dt>Login phone</dt><dd translate="no">{{ login.phone || '—' }}</dd></div>
              <div><dt>Customer email</dt><dd translate="no">{{ form.controls.email.value || '—' }}</dd></div>
              <div><dt>Customer phone</dt><dd translate="no">{{ form.controls.mobile.value || '—' }}</dd></div>
            </dl>
            <div aria-live="polite">
              @switch (matchState()) {
                @case ('MATCH') { <div class="alert ok" role="status">Matches the customer's details</div> }
                @case ('MISMATCH') { <div class="alert error" role="alert">{{ matchMessage() }}</div> }
                @default { <div class="hint" role="status">Enter the customer's email and phone to check</div> }
              }
            </div>
            @if (matchState() === 'MISMATCH') {
              <p class="hint">If the customer registered with details they no longer have, correct the login's details, or close the login
                if it was abandoned so they can register again.</p>
              <div class="row">
                <button type="button" class="btn small secondary" (click)="startFix()">Correct the login's details</button>
                <button type="button" class="btn small danger" (click)="closeChosen()">Close this login</button>
              </div>
              @if (fixing()) {
                <div class="card inset">
                  <h3>Correct the login's details</h3>
                  <div class="grid">
                    <div class="field"><label for="fix-email">New email for the login</label>
                      <input id="fix-email" type="email" [value]="fixEmail()" (input)="fixEmailChanged($any($event.target).value)"></div>
                    <div class="field"><label for="fix-phone">New phone for the login</label>
                      <input id="fix-phone" inputmode="tel" [value]="fixPhone()" (input)="fixPhone.set($any($event.target).value)"></div>
                  </div>
                  @if (fixError()) { <div class="err-text" role="alert">{{ fixError() }}</div> }
                  @if (emailChanging()) {
                    @if (codeSentTo()) {
                      <app-otp-code-input #fixOtp [email]="fixEmail()" [error]="fixOtpError()" [disabled]="loading()"
                        (complete)="fixCode.set($event)" (resend)="sendFixCode()" />
                      <p class="hint">Ask the customer for the code sent to the new email address. The change takes effect once it is confirmed.</p>
                    } @else {
                      <button type="button" class="btn small secondary" [disabled]="loading()" (click)="sendFixCode()">Send a code to the new email</button>
                    }
                  }
                  <div class="row">
                    <button type="button" class="btn small" [disabled]="loading()" (click)="saveFix()">Save the login's details</button>
                    <button type="button" class="btn small ghost" (click)="fixing.set(false)">Cancel</button>
                  </div>
                </div>
              }
            }
          } @else {
            <div class="field"><label for="login-search">Find the login by username</label>
              <input id="login-search" role="combobox" aria-autocomplete="list" aria-controls="login-results" [attr.aria-expanded]="results().length > 0"
                autocomplete="off" [value]="query()" (input)="search($any($event.target).value)" placeholder="Type at least 2 letters">
              @if (query().trim().length >= 2 && !searching() && results().length === 0) {
                <div class="hint" role="status">No customer login without a profile matches this username.</div>
              }
              <ul id="login-results" class="pick-list" role="listbox">
                @for (r of results(); track r.userId) {
                  <li role="option" aria-selected="false"><button type="button" class="btn link" (click)="choose(r)" translate="no">{{ r.username }}</button></li>
                }
              </ul></div>
          }
          @if (linkNotice()) { <div class="alert ok" role="status">{{ linkNotice() }}</div> }
        </div>
      }

      <h2>KYC</h2>
      <div class="grid">
        <div class="field"><label>Permanent address *</label>
          <textarea rows="2" formControlName="permanentAddress" [class.invalid]="form.controls.permanentAddress.touched && form.controls.permanentAddress.dirty && form.controls.permanentAddress.invalid"></textarea>
          <app-field-error [control]="form.controls.permanentAddress" [messages]="{ required: 'Enter the permanent address', minlength: 'Enter a full address (at least 5 characters)' }" /></div>
        <div class="field"><label>Current address (if different)</label><textarea rows="2" formControlName="currentAddress"></textarea></div>
        <div class="field"><label>Mobile number *</label><input formControlName="mobile" inputmode="tel" [class.invalid]="form.controls.mobile.touched && form.controls.mobile.dirty && form.controls.mobile.invalid">
          <app-field-error [control]="form.controls.mobile" [messages]="{ required: 'Enter the mobile number', pattern: 'Enter 10 to 15 digits, with an optional leading +' }" /></div>
        <div class="field"><label>Email *</label><input type="email" formControlName="email" [class.invalid]="form.controls.email.touched && form.controls.email.dirty && form.controls.email.invalid">
          <app-field-error [control]="form.controls.email" [messages]="{ required: 'Enter the email address', email: 'Enter a valid email address, such as name@example.com' }" /></div>
        <div class="field"><label>KYC document type *</label>
          <select formControlName="docType">
            @for (c of docTypes(); track c.id) { <option [value]="c.value">{{ c.value }}</option> }
          </select></div>
        <div class="field"><label>Document number *</label><input formControlName="docNumber" [class.invalid]="form.controls.docNumber.touched && form.controls.docNumber.dirty && form.controls.docNumber.invalid">
          <app-field-error [control]="form.controls.docNumber" [messages]="{ required: 'Enter the document number' }" />
          <div class="hint">{{ docHint() || 'Enter the number exactly as printed on the document' }}</div></div>
        <div class="field"><label>Document expiry date</label><input type="date" formControlName="docExpiry">
          <div class="hint">Leave blank if the document never expires.</div></div>
      </div>
      @if (chosen() && matchState() !== 'MATCH') {
        <p class="hint" role="status">The linked login's email and phone must both match the customer's before you can save.</p>
      }
      <button class="btn" [disabled]="form.invalid || loading() || (!!chosen() && matchState() !== 'MATCH')">{{ loading() ? 'Creating…' : 'Create customer' }}</button>
    </form>
    <app-confirm-dialog />
  `
})
export class StaffCustomerNewPage {
  private readonly fb = inject(FormBuilder);
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  protected readonly countries = inject(CountryService);
  protected readonly categories = signal<CustomerCategory[]>([]);
  protected readonly classes = signal<Classification[]>([]);
  protected readonly docTypes = computed(() => this.classes().filter(c => c.type === 'ID_DOC_TYPE'));
  protected readonly loading = signal(false);
  protected readonly todayStr = today();
  protected readonly error = signal('');
  protected readonly form = this.fb.group({
    fullName: ['', Validators.required],
    custType: ['INDIVIDUAL', Validators.required],
    dateOfBirth: ['', Validators.required],
    gender: ['', Validators.required],
    preferredLanguage: ['English'],
    countryOfOrigin: ['India', this.countries.validator()],
    custCategoryCode: ['REGULAR'],
    permanentAddress: ['', [Validators.required, Validators.minLength(5)]],
    currentAddress: [''],
    mobile: ['', [Validators.required, Validators.pattern(/^\+?\d{10,15}$/)]],
    email: ['', [Validators.required, Validators.email]],
    docType: ['AADHAAR', Validators.required],
    docNumber: ['', [Validators.required, idFormatValidator('docType')]],
    docExpiry: ['']
  });

  constructor() {
    this.api.categories().subscribe(c => this.categories.set(c));
    this.api.classifications().subscribe({ next: c => this.classes.set(c), error: e => this.error.set(errorMessage(e)) });
    this.countries.load();
    // the number's format depends on the document type
    this.form.controls.docType.valueChanges.subscribe(() => this.form.controls.docNumber.updateValueAndValidity());
    // the login check follows what the officer types for the customer
    this.form.controls.email.valueChanges.subscribe(() => this.checkMatch());
    this.form.controls.mobile.valueChanges.subscribe(() => this.checkMatch());
  }

  // ---------------------------------------------------------------- linking an existing login

  private readonly confirmDialog = viewChild.required(ConfirmDialog);
  private readonly fixOtp = viewChild<OtpCodeInput>('fixOtp');
  protected readonly linkOpen = signal(false);
  protected readonly query = signal('');
  protected readonly searching = signal(false);
  protected readonly results = signal<LoginOption[]>([]);
  protected readonly chosen = signal<LoginOption | null>(null);
  private readonly match = signal<LoginMatchResult | null>(null);
  protected readonly linkNotice = signal('');
  protected readonly fixing = signal(false);
  protected readonly fixEmail = signal('');
  protected readonly fixPhone = signal('');
  protected readonly fixCode = signal('');
  protected readonly fixError = signal('');
  protected readonly fixOtpError = signal('');
  protected readonly codeSentTo = signal('');
  private searchTimer: ReturnType<typeof setTimeout> | undefined;
  private matchTimer: ReturnType<typeof setTimeout> | undefined;

  /** INCOMPLETE until both the customer's email and phone are filled in validly, then the server's verdict. */
  protected matchState(): 'INCOMPLETE' | 'MATCH' | 'MISMATCH' {
    const { email, mobile } = this.form.controls;
    if (email.invalid || mobile.invalid) return 'INCOMPLETE';
    return this.match()?.state ?? 'INCOMPLETE';
  }

  protected matchMessage(): string { return this.match()?.message ?? ''; }

  protected toggleLink(open: boolean): void {
    this.linkOpen.set(open);
    if (!open) this.clearLogin();
  }

  protected search(text: string): void {
    this.query.set(text);
    clearTimeout(this.searchTimer);
    if (text.trim().length < 2) { this.results.set([]); return; }
    this.searching.set(true);
    this.searchTimer = setTimeout(() => this.api.searchLinkableLogins(text.trim()).subscribe({
      next: r => { this.results.set(r); this.searching.set(false); },
      error: e => { this.error.set(errorMessage(e)); this.searching.set(false); }
    }), 250);
  }

  protected choose(login: LoginOption): void {
    this.chosen.set(login);
    this.results.set([]);
    this.query.set('');
    this.linkNotice.set('');
    this.checkMatch(true);
  }

  protected clearLogin(): void {
    this.chosen.set(null);
    this.match.set(null);
    this.fixing.set(false);
  }

  private checkMatch(now = false): void {
    const login = this.chosen();
    clearTimeout(this.matchTimer);
    if (!login) return;
    const run = () => this.api.matchLogin(login.userId, this.form.controls.email.value ?? '', this.form.controls.mobile.value ?? '').subscribe({
      next: m => this.match.set(m),
      error: e => this.error.set(errorMessage(e))
    });
    if (now) run(); else this.matchTimer = setTimeout(run, 300);
  }

  /** Prefills the details that don't match with the ones typed for the customer. */
  protected startFix(): void {
    const m = this.match();
    this.fixEmail.set(m && !m.emailMatches ? (this.form.controls.email.value ?? '') : '');
    this.fixPhone.set(m && !m.phoneMatches ? (this.form.controls.mobile.value ?? '') : '');
    this.fixCode.set('');
    this.fixError.set('');
    this.fixOtpError.set('');
    this.codeSentTo.set('');
    this.fixing.set(true);
  }

  protected emailChanging(): boolean { return !!this.fixEmail().trim() && !this.match()?.emailMatches; }

  protected fixEmailChanged(value: string): void {
    this.fixEmail.set(value);
    this.codeSentTo.set('');
    this.fixCode.set('');
  }

  protected sendFixCode(): void {
    const login = this.chosen();
    if (!login) return;
    this.loading.set(true);
    this.fixError.set('');
    this.fixOtpError.set('');
    const again = !!this.codeSentTo();
    this.api.sendLoginEmailCode(login.userId, this.fixEmail().trim()).subscribe({
      next: r => { this.codeSentTo.set(r.sentTo); this.loading.set(false); if (again) this.fixOtp()?.restart(); },
      error: e => { (again ? this.fixOtpError : this.fixError).set(otpErrorMessage(e)); this.loading.set(false); }
    });
  }

  protected saveFix(): void {
    const login = this.chosen();
    if (!login) return;
    if (this.emailChanging() && this.fixCode().length !== 6) {
      this.fixError.set('Enter the code sent to the new email address.');
      return;
    }
    this.loading.set(true);
    this.fixError.set('');
    this.api.correctLogin(login.userId, {
      email: this.emailChanging() ? this.fixEmail().trim() : undefined,
      code: this.emailChanging() ? this.fixCode() : undefined,
      phone: this.fixPhone().trim() || undefined
    }).subscribe({
      next: updated => {
        this.loading.set(false);
        this.fixing.set(false);
        this.chosen.set(updated);
        this.linkNotice.set("The login's details were updated. Checking them again.");
        this.checkMatch(true);
      },
      error: e => {
        this.loading.set(false);
        const code = (e as { error?: { code?: string } })?.error?.code ?? '';
        if (code.startsWith('OTP_')) { this.fixOtpError.set(otpErrorMessage(e)); this.fixOtp()?.clear(); }
        else this.fixError.set(errorMessage(e));
      }
    });
  }

  protected async closeChosen(): Promise<void> {
    const login = this.chosen();
    if (!login) return;
    const reason = await this.confirmDialog().confirm({
      title: 'Close this login?',
      message: `Close the login ${login.username}? It can no longer sign in, and its email and phone become free so the customer can register again.`,
      confirmLabel: 'Close login',
      danger: true,
      reasonLabel: 'Reason for closing the login'
    });
    if (reason === null) return;
    this.api.closeLogin(login.userId, reason).subscribe({
      next: () => {
        this.clearLogin();
        this.linkNotice.set('Login closed. The customer can now register again with their current email and phone.');
      },
      error: e => this.error.set(errorMessage(e))
    });
  }


  protected docHint(): string { return formatHint(this.form.controls.docType.value); }

  protected minor(): boolean { return isMinor(this.form.controls.dateOfBirth.value); }
  protected adultDate(): string | null { return adultOn(this.form.controls.dateOfBirth.value); }

  protected submit(): void {
    if (this.form.invalid) { return; }
    const v = this.form.getRawValue();
    const id = (type: string, value: string) => this.classes().find(c => c.type === type && c.value === value)?.id;
    const date = today();
    const str = (s: string | null) => (s ?? '').trim();

    const addresses = [['PERMANENT', str(v.permanentAddress)], ['CURRENT', str(v.currentAddress)]]
      .filter(([, val]) => !!val)
      .map(([t, val]) => ({ classificationId: id('ADDRESS_TYPE', t), value: val }));
    const contacts = [['MOBILE', str(v.mobile)], ['EMAIL', str(v.email)]]
      .map(([t, val]) => ({ classificationId: id('CONTACT_TYPE', t), value: val, startDate: date }));
    const proofOfIds = [{ classificationId: id('ID_DOC_TYPE', str(v.docType)), value: str(v.docNumber), startDate: date,
      effectiveDate: date, endDate: v.docExpiry || null }];

    const missing = [...addresses, ...contacts, ...proofOfIds].some(r => r.classificationId === undefined);
    if (missing) { this.error.set('Reference data is not loaded yet. Please try again.'); return; }

    this.loading.set(true);
    this.error.set('');
    this.api.createCustomer({
      fullName: v.fullName, custType: v.custType, dateOfBirth: v.dateOfBirth, gender: v.gender,
      preferredLanguage: v.preferredLanguage, custCategoryCode: v.custCategoryCode,
      countryOfOrigin: this.countries.find(v.countryOfOrigin)?.name ?? v.countryOfOrigin,
      userId: this.chosen()?.userId ?? null,
      addresses, contacts, proofOfIds
    }).subscribe({
      next: c => void this.router.navigate(['/staff/customers', c.custId]),
      error: e => { this.error.set(errorMessage(e)); this.loading.set(false); }
    });
  }
}
