import { TestBed } from '@angular/core/testing';
import { signal } from '@angular/core';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { of } from 'rxjs';
import { CalculatorPage, principalError } from './calculator';
import { AuthService } from '../core/auth.service';
import { CalcApi } from '../core/calc-api.service';
import { CalcProductInfo, FdCalculationResponse } from '../core/calc.models';
import { amountStep, formatMoney } from '../core/money';

const PRODUCTS: CalcProductInfo[] = [
  { code: 'FD-INR', name: 'Fixed Deposit - Indian Rupee', currency: 'INR', minRate: 6.5, maxRate: 9, minAmount: 1000, maxAmount: 10000000, defaultCompoundingFrequency: 'QUARTERLY' },
  { code: 'FD-JPY', name: 'Fixed Deposit - Japanese Yen', currency: 'JPY', minRate: 0.4, maxRate: 1.5, minAmount: 100000, maxAmount: 500000000, defaultCompoundingFrequency: 'QUARTERLY' },
  { code: 'FD-KWD', name: 'Fixed Deposit - Kuwaiti Dinar', currency: 'KWD', minRate: 3.25, maxRate: 5, minAmount: 100, maxAmount: 500000, defaultCompoundingFrequency: 'QUARTERLY' }
];

/** Intl separates a currency code from the number with a no-break space; compare with a plain one. */
const plain = (text: string | null | undefined) => (text ?? '').replace(/ /g, ' ').trim();

function result(currencyCode: string, maturityAmount: number, interestEarned: number): FdCalculationResponse {
  return {
    principal: maturityAmount - interestEarned, termValue: 12, termUnit: 'MONTHS', interestType: 'SIMPLE', compoundingFrequency: null,
    calculationMethod: 'SIMPLE', productCode: null, baseRate: 1, categories: [], categoryAddOns: {}, appliedAddOn: 0,
    maxEffectiveRate: null, maxRateCapApplied: false, effectiveRate: 1, interestEarned, maturityAmount, apy: null,
    startDate: '2026-10-27', maturityDate: '2027-10-27', currencyCode, rateSource: 'PRODUCT'
  } as FdCalculationResponse;
}

describe('money in the deposit currency', () => {
  it('writes yen with no decimals, dinars with three and rupees with two (Indian grouping)', () => {
    expect(formatMoney(100401, 'JPY')).toBe('¥100,401');
    expect(plain(formatMoney(1032.629, 'KWD'))).toBe('KWD 1,032.629');
    expect(formatMoney(106660.16, 'INR')).toBe('₹1,06,660.16');
  });

  it('steps the amount input by the currency\'s smallest unit', () => {
    expect(amountStep('JPY')).toBe('1');
    expect(amountStep('KWD')).toBe('0.001');
    expect(amountStep('INR')).toBe('0.01');
  });
});

describe('principalError', () => {
  const jpy = { min: 100000, max: 500000000 };
  const kwd = { min: 100, max: 500000 };

  it('allows only the currency\'s decimals', () => {
    expect(principalError(100000.5, 'JPY', jpy)).toBe("JPY amounts can't have decimals");
    expect(principalError(100000, 'JPY', jpy)).toBeNull();
    expect(principalError(1000.125, 'KWD', kwd)).toBeNull();
    expect(principalError(1000.1255, 'KWD', kwd)).toBe('Use at most 3 decimal places');
  });

  it('uses the product limits, written in its currency', () => {
    expect(principalError(50000, 'JPY', jpy)).toBe('The minimum deposit is ¥100,000');
    expect(plain(principalError(500000.5, 'KWD', kwd))).toBe('The maximum deposit is KWD 500,000.000');
    expect(principalError(100, 'KWD', kwd)).toBeNull();
  });

  it('asks for an amount', () => {
    expect(principalError(null, 'INR', kwd)).toBe('Enter the deposit amount');
  });
});

describe('CalculatorPage', () => {
  function render() {
    TestBed.configureTestingModule({
      imports: [CalculatorPage],
      providers: [
        { provide: CalcApi, useValue: {
          categories: () => of({ rateSource: 'PRODUCT', categorySource: 'REQUEST', categories: [] }),
          products: () => of(PRODUCTS)
        } },
        { provide: AuthService, useValue: { role: signal(null), isLoggedIn: signal(false) } },
        { provide: ActivatedRoute, useValue: { snapshot: { queryParamMap: convertToParamMap({}) } } }
      ]
    });
    const fixture = TestBed.createComponent(CalculatorPage);
    fixture.detectChanges();
    return { fixture, page: fixture.componentInstance as CalculatorPage & Record<string, any> };
  }

  it('labels each product with its currency', () => {
    const { fixture } = render();
    const options = [...(fixture.nativeElement as HTMLElement).querySelectorAll('#product option')].map(o => o.textContent?.trim());
    expect(options).toContain('Fixed Deposit - Japanese Yen (JPY)');
    expect(options).toContain('Fixed Deposit - Kuwaiti Dinar (KWD)');
  });

  it('follows the chosen product: label, step and limits hint', () => {
    const { fixture, page } = render();
    const el = fixture.nativeElement as HTMLElement;
    const select = el.querySelector('#product') as HTMLSelectElement;
    select.value = 'FD-KWD';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(page['model'].productCode).toBe('FD-KWD');
    expect(el.querySelector('label[for="principal"]')?.textContent).toBe('Amount (KWD)');
    expect(el.querySelector('#principal')?.getAttribute('step')).toBe('0.001');
    expect(plain(el.textContent)).toContain('Minimum KWD 100.000 · maximum KWD 500,000.000.');
  });

  it('shows a yen result with no decimals and a dinar result with three', () => {
    const { fixture, page } = render();
    page['result'].set(result('JPY', 100401, 401));
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('.big')?.textContent).toBe('¥100,401');
    expect(el.textContent).toContain('¥401');

    page['result'].set(result('KWD', 1032.629, 32.504));
    fixture.detectChanges();
    expect(plain(el.querySelector('.big')?.textContent)).toBe('KWD 1,032.629');
  });
});
