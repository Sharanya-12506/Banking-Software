import { Pipe, PipeTransform } from '@angular/core';

/**
 * Formats an amount in its own currency, the way that currency is written:
 *  - decimals are the currency's ISO 4217 minor unit (INR 2, JPY 0, KWD/JOD/BHD/OMR 3), unless the
 *    server sends the exact count with the amount;
 *  - rupees use the Indian lakh/crore grouping (12,34,567.89), every other currency groups by thousands.
 * No conversion between currencies ever happens here.
 */
export function formatMoney(amount: number | string | null | undefined, currency: string | null | undefined,
                            decimals?: number | null): string {
  if (amount === null || amount === undefined || amount === '') { return '-'; }
  const code = (currency || 'INR').toUpperCase();
  const value = typeof amount === 'string' ? Number(amount) : amount;
  if (!Number.isFinite(value)) { return String(amount); }
  const digits = decimals ?? minorUnits(code);
  return new Intl.NumberFormat(code === 'INR' ? 'en-IN' : 'en-US', {
    style: 'currency', currency: code, minimumFractionDigits: digits, maximumFractionDigits: digits
  }).format(value);
}

/** ISO 4217 minor-unit digits, as the browser's currency data knows them. */
export function minorUnits(currency: string): number {
  try {
    return new Intl.NumberFormat('en', { style: 'currency', currency }).resolvedOptions().maximumFractionDigits ?? 2;
  } catch {
    return 2;
  }
}

/** The step of an amount input: the currency's smallest unit (JPY 1, INR 0.01, KWD 0.001). */
export function amountStep(currency: string): string {
  const d = minorUnits(currency);
  return d === 0 ? '1' : (1 / 10 ** d).toFixed(d);
}

/** {{ amount | money:'KWD' }} or {{ amount | money:acct.currencyCode:acct.currencyDecimals }} */
@Pipe({ name: 'money' })
export class MoneyPipe implements PipeTransform {
  transform(amount: number | string | null | undefined, currency: string | null | undefined, decimals?: number | null): string {
    return formatMoney(amount, currency, decimals);
  }
}
