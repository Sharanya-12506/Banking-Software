import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse } from '@angular/common/http';
import { signal } from '@angular/core';
import { of, throwError } from 'rxjs';
import { ProductsPage, feeValueRequired } from './products';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { Product, ProductFee } from '../core/models';

const PRODUCTS: Product[] = [
  { PRODUCT_CODE: 'FD-INR', PRODUCT_NAME: 'Fixed Deposit - Indian Rupee', PRODUCT_TYPE: 'FD', CURRENCY: 'INR', STATUS: 'ACTIVE', MIN_AMOUNT: 1000, MAX_AMOUNT: 10000000 },
  { PRODUCT_CODE: 'FD-NEW', PRODUCT_NAME: 'New draft deposit', PRODUCT_TYPE: 'FD', CURRENCY: 'KWD', STATUS: 'DRAFT', MIN_AMOUNT: 100, MAX_AMOUNT: 500000 }
];
const FEES: ProductFee[] = [
  { FEE_RATE_ID: 'FD-INR-TDS', PRODUCT_CODE: 'FD-INR', CATEGORY_CODE: null, FEE_TYPE: 'TDS', FEE_NAME: 'Tax deducted at source',
    FEE_AMOUNT: null, FEE_PERCENT: 10, TRIGGER_EVENT: 'INTEREST_CREDIT', EFFECTIVE_DATE: '2026-01-01', EXPIRY_DATE: null },
  { FEE_RATE_ID: 'FD-INR-WDC', PRODUCT_CODE: 'FD-INR', CATEGORY_CODE: 'SENIOR_CITIZEN', FEE_TYPE: 'WITHDRAWAL_CHARGE', FEE_NAME: 'Premature withdrawal charge',
    FEE_AMOUNT: 200, FEE_PERCENT: null, TRIGGER_EVENT: 'PREMATURE_WITHDRAWAL', EFFECTIVE_DATE: '2026-01-01', EXPIRY_DATE: '2027-12-31' }
];

type Page = ProductsPage & Record<string, any>;

describe('ProductsPage fees', () => {
  let fixture: ComponentFixture<ProductsPage>;
  let page: Page;
  let api: Record<string, ReturnType<typeof vi.fn>>;

  function render(role: 'ADMIN' | 'BANK_OFFICER' | 'CUSTOMER' | null) {
    api = {
      products: vi.fn(() => of({ items: PRODUCTS, limit: 200, offset: 0, total: PRODUCTS.length })),
      productRates: vi.fn(() => of([])),
      productFees: vi.fn(() => of({ items: FEES, limit: 500, offset: 0, total: FEES.length })),
      createProductFee: vi.fn(() => of({})),
      deleteProductFee: vi.fn(() => of(null))
    };
    TestBed.configureTestingModule({
      imports: [ProductsPage],
      providers: [
        { provide: ApiService, useValue: api },
        { provide: AuthService, useValue: { role: signal(role), isLoggedIn: signal(role !== null) } }
      ]
    });
    fixture = TestBed.createComponent(ProductsPage);
    page = fixture.componentInstance as Page;
    fixture.detectChanges();
  }

  /** The page's card (product, rates, fees) for one product. */
  const card = (code: string) => page['allCards']().find((c: { product: Product }) => c.product.PRODUCT_CODE === code)!;

  /** Expands a product's row in Manage products (rate rows, then fees). */
  function open(code: string) {
    page['toggleRates'](card(code));
    fixture.detectChanges();
  }

  const text = () => (fixture.nativeElement as HTMLElement).textContent ?? '';
  const buttons = (label: string) => [...(fixture.nativeElement as HTMLElement).querySelectorAll('button')]
    .filter(b => b.textContent?.trim() === label);

  function fill(values: Record<string, unknown>) {
    page['feeForm'].patchValue(values);
    fixture.detectChanges();
  }

  describe('who sees what', () => {
    it('shows an admin the fees, Delete buttons and the Add form, even on an ACTIVE product', () => {
      render('ADMIN');
      open('FD-INR');
      expect(text()).toContain('Fees for FD-INR');
      expect(text()).toContain('Tax deducted at source');
      expect(buttons('Delete').length).toBe(2);
      expect(buttons('Add fee').length).toBe(1);
    });

    it('formats amounts in the product currency, percentages as percent, and a blank category as All customers', () => {
      render('ADMIN');
      open('FD-INR');
      const rows = [...(fixture.nativeElement as HTMLElement).querySelectorAll('tr')].map(r => r.textContent ?? '');
      const tds = rows.find(r => r.includes('Tax deducted at source'))!;
      const wdc = rows.find(r => r.includes('Premature withdrawal charge'))!;
      expect(tds).toContain('10.00%');
      expect(tds).toContain('All customers');
      expect(wdc).toContain('₹200.00');
      expect(wdc).toContain('Senior citizen');
      expect(wdc).toContain('2027-12-31');
    });

    it('gives an officer no Add form on an ACTIVE product and no Delete anywhere', () => {
      render('BANK_OFFICER');
      open('FD-INR');
      expect(text()).toContain('Fees for FD-INR');
      expect(buttons('Add fee').length).toBe(0);
      expect(buttons('Delete').length).toBe(0);
    });

    it('lets an officer add fees to a DRAFT product', () => {
      render('BANK_OFFICER');
      open('FD-NEW');
      expect(buttons('Add fee').length).toBe(1);
      expect(text()).toContain('No fees yet.');
    });

    it('never asks for fees for a customer or a guest, and shows no fee block', () => {
      for (const role of ['CUSTOMER', null] as const) {
        TestBed.resetTestingModule();
        render(role);
        expect(api['productFees']).not.toHaveBeenCalled();
        expect(text()).not.toContain('Fees for');
        expect(text()).not.toContain('Add fee');
      }
    });
  });

  describe('the add-fee form', () => {
    beforeEach(() => {
      render('ADMIN');
      open('FD-NEW');
    });

    it('needs a type, a name and an amount', () => {
      const form = page['feeForm'];
      expect(form.invalid).toBe(true);
      fill({ feeType: 'PROCESSING', feeName: 'Processing fee' });
      expect(form.invalid).toBe(true);
      fill({ amount: 5.5 });
      expect(form.valid).toBe(true);
    });

    it('sends only the amount, and a blank category as null', () => {
      fill({ feeType: 'processing', feeName: ' Processing fee ', amount: 5.12, trigger: 'account_opening' });
      page['addFee'](card('FD-NEW'));
      expect(api['createProductFee']).toHaveBeenCalledWith(expect.objectContaining({
        FEE_RATE_ID: 'FD-NEW-F1', PRODUCT_CODE: 'FD-NEW', FEE_TYPE: 'PROCESSING', FEE_NAME: 'Processing fee',
        FEE_AMOUNT: 5.12, FEE_PERCENT: null, CATEGORY_CODE: null, TRIGGER_EVENT: 'ACCOUNT_OPENING'
      }));
    });

    it('switching to Percent clears the amount, so exactly one value is ever sent', () => {
      fill({ feeType: 'PREMATURE_PENALTY', feeName: 'Premature withdrawal penalty', amount: 200, category: 'WOMEN' });
      fill({ basis: 'PERCENT' });
      const form = page['feeForm'];
      expect(form.controls.amount.value).toBeNull();
      expect(form.invalid).toBe(true);
      fill({ percent: 150 });
      expect(form.controls.percent.hasError('max')).toBe(true);
      fill({ percent: 1.5 });
      expect(form.valid).toBe(true);

      page['addFee'](card('FD-NEW'));
      expect(api['createProductFee']).toHaveBeenCalledWith(expect.objectContaining({
        FEE_AMOUNT: null, FEE_PERCENT: 1.5, CATEGORY_CODE: 'WOMEN'
      }));
    });

    it('the group rule asks for the value of the chosen basis only', () => {
      const group = page['feeForm'];
      fill({ basis: 'AMOUNT', amount: null, percent: null });
      expect(feeValueRequired(group)).toEqual({ feeValue: true });
      fill({ amount: 0 });
      expect(feeValueRequired(group)).toBeNull();
    });

    it('refuses more decimals than product-service stores, instead of letting it round them', () => {
      // FD-NEW is a KWD product: 3 decimals in the currency, but fee amounts are stored with 2
      fill({ feeType: 'PROCESSING', feeName: 'Processing fee', amount: 5.125 });
      expect(page['feeForm'].controls.amount.hasError('decimals')).toBe(true);
      fill({ amount: 5.12 });
      expect(page['feeForm'].valid).toBe(true);
      expect(page['feeStep']('KWD')).toBe('0.01');
      expect(page['feeStep']('JPY')).toBe('1');
      expect(page['feeDecimalsMessage']('JPY')).toBe('JPY fees must be whole amounts');
    });

    for (const [status, message] of [
      [409, 'Product fee already exists: FD-NEW-F1'],
      [400, 'Set exactly one of FEE_AMOUNT or FEE_PERCENT'],
      [403, 'Only an admin can price a live product']
    ] as const) {
      it(`shows the service's ${status} message inline, in the fee block`, () => {
        api['createProductFee'].mockReturnValue(throwError(() => new HttpErrorResponse({ status, error: { message } })));
        fill({ feeType: 'PROCESSING', feeName: 'Processing fee', amount: 5 });
        page['addFee'](card('FD-NEW'));
        fixture.detectChanges();
        const alert = (fixture.nativeElement as HTMLElement).querySelector('[role="alert"]');
        expect(alert?.textContent).toContain(message);
        expect(page['error']()).toBe('');
      });
    }
  });

  describe('deleting a fee', () => {
    it('asks first, and does nothing when the admin cancels', () => {
      render('ADMIN');
      open('FD-INR');
      const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
      buttons('Delete')[0].click();
      expect(confirm).toHaveBeenCalledWith('Delete fee FD-INR-TDS?');
      expect(api['deleteProductFee']).not.toHaveBeenCalled();

      confirm.mockReturnValue(true);
      buttons('Delete')[0].click();
      expect(api['deleteProductFee']).toHaveBeenCalledWith('FD-INR-TDS');
      confirm.mockRestore();
    });
  });
});
