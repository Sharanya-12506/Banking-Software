import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ApiService } from '../core/api.service';
import { Classification } from '../core/models';
import { errorMessage } from '../core/errors';

/** ADMIN only: the reference values (name/address/contact/ID-document types) used by the customer records. */
@Component({
  selector: 'app-admin-classifications',
  imports: [FormsModule],
  template: `
    <h1>Classifications</h1>
    <p class="sub">Reference values for typed customer data. Removing a value hides it from new entries; existing records keep their history.</p>
    @if (error()) { <div class="alert error">{{ error() }}</div> }
    <div class="card">
      <h2>Add a value</h2>
      <div class="row">
        <select style="max-width:230px" [(ngModel)]="type">
          @for (t of typeNames(); track t) { <option [value]="t">{{ t }}</option> }
        </select>
        <input style="max-width:230px" placeholder="VALUE, e.g. VOTER_ID" [(ngModel)]="value" [class.invalid]="valueMissing">
        <button class="btn small" [disabled]="false" (click)="add()">Add</button>
        @if (valueMissing) { <div class="err-text">Enter a value to add</div> }
      </div>
    </div>
    @for (g of groups(); track g.type) {
      <div class="card">
        <h2>{{ g.type }}</h2>
        <ul class="records">
          @for (c of g.items; track c.id) {
            <li><span class="mono">{{ c.value }}</span><button class="btn link" (click)="remove(c)">Remove</button></li>
          }
        </ul>
      </div>
    }
  `
})
export class AdminClassificationsPage {
  private readonly api = inject(ApiService);
  protected readonly items = signal<Classification[]>([]);
  protected readonly error = signal('');
  protected type = 'ID_DOC_TYPE';
  protected value = '';
  protected readonly typeNames = computed(() => ['NAME_TYPE', 'ADDRESS_TYPE', 'CONTACT_TYPE', 'ID_DOC_TYPE', 'IDENTIFICATION_TYPE']);
  protected readonly groups = computed(() => {
    const map = new Map<string, Classification[]>();
    for (const c of this.items()) { map.set(c.type, [...(map.get(c.type) ?? []), c]); }
    return [...map.entries()].map(([type, items]) => ({ type, items }));
  });

  constructor() { this.load(); }

  private load(): void { this.api.classifications().subscribe({ next: c => this.items.set(c), error: e => this.error.set(errorMessage(e)) }); }

  protected valueMissing = false;

  protected add(): void {
    this.valueMissing = !this.value.trim();
    if (this.valueMissing) { return; }
    this.error.set('');
    this.api.addClassification({ type: this.type, value: this.value.trim() }).subscribe({
      next: () => { this.value = ''; this.load(); },
      error: e => this.error.set(errorMessage(e))
    });
  }

  protected remove(c: Classification): void {
    this.error.set('');
    this.api.deleteClassification(c.id).subscribe({ next: () => this.load(), error: e => this.error.set(errorMessage(e)) });
  }
}
