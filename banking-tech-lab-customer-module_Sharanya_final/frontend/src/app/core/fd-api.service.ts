import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { BatchRun, BusinessClock, CreateFdAccountRequest, FdAccount, FdAccountSummary, FdOpenRequest, FdPage, FdTransaction, RateQuote,
  GlAccount, InterestPreview, PortfolioLine, ProductSummary, WithdrawalQuote, WithdrawalResult } from './fd.models';

/**
 * Calls to the FD service (port 8081). Paths are relative; the dev proxy forwards them.
 * Everything the FD pages need is here, so no screen calls HttpClient directly.
 */
@Injectable({ providedIn: 'root' })
export class FdApi {
  private readonly http = inject(HttpClient);

  listAccounts(acctNum: string, page: number, size: number) {
    let params = new HttpParams().set('page', page).set('size', size);
    if (acctNum) { params = params.set('acctNum', acctNum); }
    return this.http.get<FdPage<FdAccountSummary>>('/fd-accounts', { params });
  }

  getAccount(fdaId: string) { return this.http.get<FdAccount>(`/fd-accounts/${fdaId}`); }

  transactions(fdaId: string) {
    return this.http.get<FdPage<FdTransaction>>(`/fd-accounts/${fdaId}/transactions`, { params: { size: 50 } });
  }

  createAccount(body: CreateFdAccountRequest) { return this.http.post<FdAccount>('/fd-accounts', body); }

  /** The rate the customer would get (customers: their own; staff pass custId). */
  rateQuote(productCode: string, principal: number, tenureMonths: number, custId?: string) {
    const params: Record<string, string | number> = { productCode, principal, tenureMonths };
    if (custId) { params['custId'] = custId; }
    return this.http.get<RateQuote>('/fd-accounts/rate-quote', { params });
  }

  requestOpening(body: CreateFdAccountRequest) { return this.http.post<FdOpenRequest>('/fd-open-requests', body); }

  /** Staff: every request (or one status). A customer: their own. */
  openRequests(status?: string) {
    return this.http.get<FdOpenRequest[]>('/fd-open-requests', { params: status ? { status } : {} });
  }

  approveOpenRequest(id: number) { return this.http.post<FdOpenRequest>(`/fd-open-requests/${id}/approve`, {}); }

  rejectOpenRequest(id: number, reason: string) { return this.http.post<FdOpenRequest>(`/fd-open-requests/${id}/reject`, { reason }); }

  cancelOpenRequest(id: number) { return this.http.post<FdOpenRequest>(`/fd-open-requests/${id}/cancel`, {}); }

  withdrawalQuote(fdaId: string) { return this.http.post<WithdrawalQuote>(`/fd-accounts/${fdaId}/withdrawal-quote`, {}); }

  /** Confirms a withdrawal. The quote the customer saw is sent back so the server can detect a change. */
  withdraw(fdaId: string, expectedQuote: WithdrawalQuote, remarks: string) {
    return this.http.post<WithdrawalResult>(`/fd-accounts/${fdaId}/withdraw`, { expectedQuote, remarks });
  }

  renew(fdaId: string, tenureMonths: number | null) {
    return this.http.post<FdAccount>(`/fd-accounts/${fdaId}/renew`, tenureMonths ? { tenureMonths } : {});
  }

  // Operations (staff; running jobs and moving the date are admin only, the server enforces it)

  businessClock() { return this.http.get<BusinessClock>('/business-clock'); }

  setBusinessDate(businessDate: string) { return this.http.put<BusinessClock>('/business-clock', { businessDate }); }

  advanceBusinessDate(days: number) { return this.http.post<BusinessClock>('/business-clock/advance', { days }); }

  runEndOfDay() { return this.http.post<BusinessClock>('/business-clock/eod', {}); }

  batchRuns(jobName: string) { return this.http.get<BatchRun[]>(`/batch-jobs/${jobName}/runs`); }

  runBatch(jobName: string, businessDate: string) {
    return this.http.post<BatchRun>(`/batch-jobs/${jobName}/runs`, { businessDate });
  }

  glAccounts() { return this.http.get<GlAccount[]>('/gl-accounts'); }

  interestPreview(fdaId: string, periodStart: string, periodEnd: string) {
    return this.http.post<InterestPreview>(`/fd-accounts/${fdaId}/interest-calculations`, { periodStart, periodEnd });
  }

  // Reports (Lab L21)

  fdSummary() { return this.http.get<ProductSummary[]>('/report/fd-summary'); }

  fdSummaryCsv() { return this.http.get('/report/fd-summary', { params: { format: 'csv' }, responseType: 'blob' }); }

  portfolio(custId: string | null) {
    let params = new HttpParams();
    if (custId) { params = params.set('custId', custId); }
    return this.http.get<PortfolioLine[]>('/report/customer-portfolio', { params });
  }

  portfolioCsv(custId: string | null) {
    let params = new HttpParams().set('format', 'csv');
    if (custId) { params = params.set('custId', custId); }
    return this.http.get('/report/customer-portfolio', { params, responseType: 'blob' });
  }
}