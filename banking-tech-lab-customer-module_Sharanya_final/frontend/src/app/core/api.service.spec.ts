import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApiService } from './api.service';
import { ProductFeeRequest } from './models';

describe('ApiService product fees', () => {
  let api: ApiService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    api = TestBed.inject(ApiService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lists every fee in one page of up to 500', () => {
    let total = 0;
    api.productFees().subscribe(page => total = page.items.length);

    const req = http.expectOne(r => r.url === '/api/product-fee');
    expect(req.request.method).toBe('GET');
    expect(req.request.params.get('limit')).toBe('500');
    req.flush({ items: [{ FEE_RATE_ID: 'FD-INR-TDS', PRODUCT_CODE: 'FD-INR' }], limit: 500, offset: 0, total: 1 });
    expect(total).toBe(1);
  });

  it('creates a fee with the upper-case field names product-service expects', () => {
    const body: ProductFeeRequest = {
      FEE_RATE_ID: 'FD-JPY-F4', PRODUCT_CODE: 'FD-JPY', CATEGORY_CODE: null, FEE_TYPE: 'PROCESSING', FEE_NAME: 'Processing fee',
      FEE_AMOUNT: 500, FEE_PERCENT: null, TRIGGER_EVENT: 'ACCOUNT_OPENING', EFFECTIVE_DATE: '2026-10-27', EXPIRY_DATE: null
    };
    api.createProductFee(body).subscribe();

    const req = http.expectOne('/api/product-fee');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual(body);
    req.flush({ ...body });
  });

  it('deletes a fee by its ID', () => {
    api.deleteProductFee('FD-INR-WDC').subscribe();

    const req = http.expectOne('/api/product-fee/FD-INR-WDC');
    expect(req.request.method).toBe('DELETE');
    req.flush(null, { status: 204, statusText: 'No Content' });
  });
});
