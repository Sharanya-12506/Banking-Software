import { Injectable, inject, signal } from '@angular/core';
import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';
import { ApiService } from './api.service';
import { Country } from './models';

/**
 * The country list (full names) for the type-to-search country field, and each country's currency.
 * Loaded once from the customer service, which also validates the value on save.
 */
@Injectable({ providedIn: 'root' })
export class CountryService {
  private readonly api = inject(ApiService);
  readonly list = signal<Country[]>([]);
  private loading = false;

  load(): void {
    if (this.loading || this.list().length) { return; }
    this.loading = true;
    this.api.countries().subscribe({ next: c => this.list.set(c), error: () => { this.loading = false; } });
  }

  find(name: string | null | undefined): Country | undefined {
    const key = (name ?? '').trim().toLowerCase();
    return this.list().find(c => c.name.toLowerCase() === key);
  }

  /** Valid when empty or one of the listed countries (any capitalisation). */
  validator(): ValidatorFn {
    return (control: AbstractControl): ValidationErrors | null => {
      const value = (control.value ?? '').trim();
      if (!value || !this.list().length) { return null; }
      return this.find(value) ? null : { country: true };
    };
  }
}
