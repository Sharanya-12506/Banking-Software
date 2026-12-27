import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ApiService } from '../core/api.service';
import { CustomerPage } from '../core/models';
import { errorMessage } from '../core/errors';

@Component({
  selector: 'app-staff-customers',
  imports: [FormsModule, RouterLink],
  template: `
    <div class="spread">
      <div><h1>Customers</h1><p class="sub">Search by name or customer ID. Pending customers are waiting for KYC verification.</p></div>
      <a class="btn" routerLink="/staff/customers/new">New customer</a>
    </div>
    @if (error()) { <div class="alert error">{{ error() }}</div> }

    <div class="card">
      <div class="row" style="margin-bottom:14px">
        <input style="max-width:320px" placeholder="Search name or CUST id…" [(ngModel)]="q" (keyup.enter)="search()">
        <select style="max-width:180px" [(ngModel)]="status" (ngModelChange)="search()">
          <option value="">All statuses</option><option value="PENDING">Pending</option><option value="ACTIVE">Active</option>
          <option value="SUSPENDED">Suspended</option><option value="CLOSED">Closed</option>
        </select>
        <button class="btn small" (click)="search()">Search</button>
      </div>

      @if (result(); as r) {
        <table>
          <thead><tr>
            <th [attr.aria-sort]="ariaSort('id')"><button type="button" class="sort" (click)="sortOn('id')">Customer ID <span class="arrow">{{ arrow('id') }}</span></button></th>
            <th [attr.aria-sort]="ariaSort('name')"><button type="button" class="sort" (click)="sortOn('name')">Name <span class="arrow">{{ arrow('name') }}</span></button></th>
            <th>Status</th><th>Category</th>
            <th [attr.aria-sort]="ariaSort('dob')"><button type="button" class="sort" (click)="sortOn('dob')">Date of birth <span class="arrow">{{ arrow('dob') }}</span></button></th>
            <th></th></tr></thead>
          <tbody>
            @for (c of r.content; track c.custId) {
              <tr class="click">
                <td class="mono">{{ c.custId }}</td><td>{{ c.fullName }}</td>
                <td><span class="chip {{ c.status }}">{{ c.status }}</span></td>
                <td>{{ c.custCategoryCode }}</td><td>{{ c.dateOfBirth || '-' }}</td>
                <td><a [routerLink]="['/staff/customers', c.custId]">Open</a></td>
              </tr>
            } @empty {
              <tr><td colspan="6" class="muted">No customers found.</td></tr>
            }
          </tbody>
        </table>
        <div class="spread" style="margin-top:14px">
          <span class="muted">{{ r.totalElements }} customer(s), page {{ r.page + 1 }} of {{ r.totalPages || 1 }}</span>
          <div class="row">
            <button class="btn ghost small" [disabled]="r.page === 0" (click)="go(r.page - 1)">Previous</button>
            <button class="btn ghost small" [disabled]="r.page + 1 >= r.totalPages" (click)="go(r.page + 1)">Next</button>
          </div>
        </div>
      }
    </div>
  `,
  styles: [`
    .sort { background: none; border: 0; padding: 0; font: inherit; color: inherit; text-transform: inherit;
            letter-spacing: inherit; cursor: pointer; display: inline-flex; gap: 4px; align-items: center; }
    .sort:hover { color: var(--text, inherit); text-decoration: underline; }
    .arrow { font-size: 0.85em; opacity: 0.8; }
  `]
})
export class StaffCustomersPage {
  private readonly api = inject(ApiService);
  protected readonly result = signal<CustomerPage | null>(null);
  protected readonly error = signal('');
  protected q = '';
  protected status = '';
  /** One column sorted at a time; '' = default order (newest first). */
  protected readonly sortBy = signal<'' | 'id' | 'name' | 'dob'>('');
  protected readonly direction = signal<'asc' | 'desc'>('asc');

  constructor() { this.go(0); }

  protected search(): void { this.go(0); }

  /** First click sorts ascending, the next click on the same column flips it; another column starts ascending. */
  protected sortOn(column: 'id' | 'name' | 'dob'): void {
    if (this.sortBy() === column) {
      this.direction.update(d => d === 'asc' ? 'desc' : 'asc');
    } else {
      this.sortBy.set(column);
      this.direction.set('asc');
    }
    this.go(0);
  }

  protected arrow(column: 'id' | 'name' | 'dob'): string {
    if (this.sortBy() !== column) { return '↕'; }
    return this.direction() === 'asc' ? '▲' : '▼';
  }

  protected ariaSort(column: 'id' | 'name' | 'dob'): string {
    if (this.sortBy() !== column) { return 'none'; }
    return this.direction() === 'asc' ? 'ascending' : 'descending';
  }

  protected go(page: number): void {
    this.error.set('');
    this.api.searchCustomers(this.q.trim(), this.status, page, 15, this.sortBy(), this.direction()).subscribe({
      next: r => this.result.set(r),
      error: e => this.error.set(errorMessage(e))
    });
  }
}
