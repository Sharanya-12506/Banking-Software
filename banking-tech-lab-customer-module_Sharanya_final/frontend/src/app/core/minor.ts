import { today as businessToday } from './business-time';

/** Age of majority: below it, an account is a minor account operated by a guardian. */
export const MAJORITY_AGE = 18;

/** The day the customer turns 18 (YYYY-MM-DD), or null without a valid date of birth. */
export function adultOn(dateOfBirth: string | null | undefined): string | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(dateOfBirth ?? '');
  return m ? `${Number(m[1]) + MAJORITY_AGE}-${m[2]}-${m[3]}` : null;
}

/**
 * True while the customer is under 18 on {@code today} (YYYY-MM-DD, default the business date). Worked out from the
 * date of birth each time it is shown, so the minor notice disappears by itself on the 18th birthday.
 */
export function isMinor(dateOfBirth: string | null | undefined, today = businessToday()): boolean {
  const adult = adultOn(dateOfBirth);
  return !!adult && today < adult;
}
