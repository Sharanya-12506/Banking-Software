import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { CalcProductInfo, CategoryListResponse, FdCalculationRequest, FdCalculationResponse, FdReportResponse } from './calc.models';

/** Calls to the FD calculator (port 8082). Paths start with /api/fd; the dev proxy forwards them. */
@Injectable({ providedIn: 'root' })
export class CalcApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/fd';

  categories(productCode: string | null) {
    let params = new HttpParams();
    if (productCode) { params = params.set('productCode', productCode); }
    return this.http.get<CategoryListResponse>(`${this.base}/categories`, { params });
  }

  products() { return this.http.get<CalcProductInfo[]>(`${this.base}/products`); }

  myCategories() { return this.http.get<string[]>(`${this.base}/my-categories`); }

  calculate(body: FdCalculationRequest) { return this.http.post<FdCalculationResponse>(`${this.base}/calculate`, body); }

  addToReport(body: FdCalculationRequest) { return this.http.post<FdReportResponse>(`${this.base}/report`, body); }

  downloadReport() { return this.http.get(`${this.base}/report/download`, { responseType: 'blob' }); }
}
