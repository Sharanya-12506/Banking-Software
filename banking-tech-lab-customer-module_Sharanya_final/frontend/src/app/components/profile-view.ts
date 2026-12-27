import { Component, computed, input, output } from '@angular/core';
import { ChildRecord, CustomerProfile } from '../core/models';
import { adultOn, isMinor } from '../core/minor';

export interface RemoveEvent { path: string; id: number; }

interface Section { title: string; path: string; items: ChildRecord[]; }

/** Read-only rendering of a customer profile. Shows a Remove button per record when `canDelete` is set (staff). */
@Component({
  selector: 'app-profile-view',
  template: `
    @if (profile(); as p) {
      <div class="card">
        <div class="spread">
          <h2>{{ p.fullName }}</h2>
          <div class="row">
            @if (minor()) { <span class="chip">MINOR</span> }
            <span class="chip {{ p.status }}">{{ p.status }}</span>
          </div>
        </div>
        @if (minor()) {
          <div class="alert info">Minor account: operated by a parent or guardian until {{ adultDate() }}, when the customer turns 18.</div>
        }
        <dl class="facts">
          <div><dt>Customer ID</dt><dd class="mono">{{ p.custId }}</dd></div>
          <div><dt>Date of birth</dt><dd>{{ p.dateOfBirth || '-' }}</dd></div>
          <div><dt>Gender</dt><dd>{{ p.gender || '-' }}</dd></div>
          <div><dt>Language</dt><dd>{{ p.preferredLanguage || '-' }}</dd></div>
          <div><dt>Country</dt><dd>{{ p.countryOfOrigin || '-' }}</dd></div>
          <div><dt>Category</dt><dd>{{ p.custCategoryCode || '-' }}</dd></div>
          <div><dt>Type</dt><dd>{{ p.custType }}</dd></div>
          <div><dt>Effective from</dt><dd>{{ p.effectiveDate || '-' }}</dd></div>
          @if (canDelete()) {
            <div><dt>Online login</dt><dd>{{ p.loginLinked ? 'Linked' : 'Not registered online yet' }}</dd></div>
          }
        </dl>
      </div>
      <div class="grid two">
        @for (s of sections(); track s.path) {
          <div class="card">
            <h2>{{ s.title }}</h2>
            @if (s.items.length) {
              <ul class="records">
                @for (r of s.items; track r.id) {
                  <li>
                    <span>
                      <span class="tag">{{ r.classificationValue }}</span><span class="mono">{{ display(r) }}</span>
                      @if (r.startDate) { <span class="muted"> · from {{ r.startDate }}</span> }
                      @if (r.endDate) { <span class="muted"> · {{ r.endDate.startsWith('9999') ? 'no expiry' : 'to ' + r.endDate }}</span> }
                    </span>
                    @if (canDelete()) {
                      <button class="btn link" (click)="remove.emit({ path: s.path, id: r.id })">Remove</button>
                    }
                  </li>
                }
              </ul>
            } @else {
              <p class="muted">None on file.</p>
            }
          </div>
        }
      </div>
    }
  `
})
export class ProfileView {
  readonly profile = input<CustomerProfile | null>(null);
  readonly canDelete = input(false);
  readonly showIdentifications = input(false);
  readonly remove = output<RemoveEvent>();

  /** Under 18 today: worked out from the date of birth each time, so the notice stops on the 18th birthday. */
  protected readonly minor = computed(() => isMinor(this.profile()?.dateOfBirth));
  protected readonly adultDate = computed(() => adultOn(this.profile()?.dateOfBirth));

  protected readonly sections = computed<Section[]>(() => {
    const p = this.profile();
    if (!p) { return []; }
    const out: Section[] = [
      { title: 'Names', path: 'names', items: p.names ?? [] },
      { title: 'Addresses', path: 'addresses', items: p.addresses ?? [] },
      { title: 'Contacts', path: 'contacts', items: p.contacts ?? [] },
      { title: 'KYC documents', path: 'proof-of-id', items: p.proofOfIds ?? [] }
    ];
    if (this.showIdentifications()) {
      out.push({ title: 'Internal identifications', path: 'identification', items: p.identifications ?? [] });
    }
    return out;
  });

  protected display(r: ChildRecord): string { return r.value ?? r.idItem ?? ''; }
}
