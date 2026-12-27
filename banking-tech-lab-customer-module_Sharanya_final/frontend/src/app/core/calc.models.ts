/**
 * Shapes of the data exchanged with calculator-service (/api/fd/...).
 * They mirror the Java DTOs in calculator-service (Group 6 FD + Product & Pricing).
 */
export type TermUnit = 'DAYS' | 'MONTHS' | 'YEARS';
export type CalcInterestType = 'SIMPLE' | 'COMPOUND';
export type CompoundingFrequency = 'MONTHLY' | 'QUARTERLY' | 'HALF_YEARLY' | 'ANNUALLY';

export interface Term {
  value: number;
  unit: TermUnit;
}

export interface FdCalculationRequest {
  principal: number;
  term: Term;
  baseRate: number | null;
  categories: string[];
  interestType: CalcInterestType;
  compoundingFrequency: CompoundingFrequency | null;
  productCode: string | null;
}

export interface FdCalculationResponse {
  principal: number;
  termValue: number;
  termUnit: TermUnit;
  interestType: CalcInterestType;
  compoundingFrequency: CompoundingFrequency | null;
  calculationMethod: string;
  productCode: string | null;
  baseRate: number;
  categories: string[];
  categoryAddOns: Record<string, number>;
  /** Sum of the applied extras (they stack with no limit; Super Senior replaces Senior). */
  appliedAddOn: number;
  maxEffectiveRate: number | null;
  maxRateCapApplied: boolean;
  effectiveRate: number;
  interestEarned: number;
  maturityAmount: number;
  apy: number | null;
  startDate: string;
  maturityDate: string;
  currencyCode: string;
  rateSource: string;
}

export interface CategoryInfo {
  code: string;
  name: string;
  additionalRatePercent: number | null;
}

export interface CategoryListResponse {
  rateSource: string;
  categorySource: string;
  categories: CategoryInfo[];
}

export interface CalcProductInfo {
  code: string;
  name: string;
  /** ISO code of the product (INR, JPY, KWD...): amounts are entered and shown in it. */
  currency: string | null;
  minRate: number | null;
  maxRate: number | null;
  minAmount: number | null;
  maxAmount: number | null;
  defaultCompoundingFrequency: string | null;
}

export interface FdReportResponse {
  calculation: FdCalculationResponse;
  report: { fileName: string; csvRow: string; rowsInFile: number };
}
