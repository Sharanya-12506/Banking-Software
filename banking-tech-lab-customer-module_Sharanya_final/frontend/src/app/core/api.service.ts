import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import {
  ChangeOtpResponse, ChildRequest, LoginMatchResult, LoginOption, Classification, Country, CurrentUser, CustomerCategory, CustomerPage, CustomerProfile, Product, ProductFee, ProductFeePage, ProductFeeRequest, ProductPage, ProductRate, ProductRateRequest, ProductRequest,
  SavingsAccount, SavingsSummary, SavingsTransaction
} from './models';

function changeHeader(changeToken?: string): Record<string, string> {
  return changeToken ? { 'X-Change-Token': changeToken } : {};
}

@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);

  me() { return this.http.get<CurrentUser>('/api/auth/me'); }

  classifications(type?: string) {
    return this.http.get<Classification[]>('/api/classification', { params: type ? { type } : {} });
  }
  addClassification(body: { type: string; value: string }) { return this.http.post<Classification>('/api/classification', body); }
  deleteClassification(id: number) { return this.http.delete<void>(`/api/classification/${id}`); }
  categories() { return this.http.get<CustomerCategory[]>('/api/customer-category'); }

  ownProfile() { return this.http.get<CustomerProfile>('/api/customer/profile'); }
  onboard(body: unknown) { return this.http.post<CustomerProfile>('/api/customer/profile', body); }
  /** Claim a profile a bank officer created earlier (customer id + date of birth + a value the bank holds). */
  linkCustomer(body: { custId: string; dateOfBirth: string; verification: string }) {
    return this.http.post<CustomerProfile>('/api/customer/profile/link', body);
  }

  /** sortBy: 'id' | 'name' | 'dob' (one at a time); without it the newest customers come first. */
  searchCustomers(name: string, status: string, page: number, size: number, sortBy = '', direction: 'asc' | 'desc' = 'asc') {
    let params = new HttpParams().set('page', page).set('size', size);
    if (sortBy) { params = params.set('sortBy', sortBy).set('direction', direction); }
    if (name) { params = params.set('name', name); }
    if (status) { params = params.set('status', status); }
    return this.http.get<CustomerPage>('/api/customer', { params });
  }
  getCustomer(custId: string, unmask: boolean) {
    return this.http.get<CustomerProfile>(`/api/customer/${custId}`, { params: { unmask } });
  }
  createCustomer(body: unknown) { return this.http.post<CustomerProfile>('/api/customer', body); }
  updateCustomer(custId: string, body: unknown) { return this.http.put<CustomerProfile>(`/api/customer/${custId}`, body); }
  deleteCustomer(custId: string) { return this.http.delete<void>(`/api/customer/${custId}`); }

  /** Changes to names, contacts, addresses and KYC documents need a change token from verifyChangeOtp. */
  addRecord(custId: string, path: string, body: ChildRequest, changeToken?: string) {
    return this.http.post(`/api/customer/${custId}/${path}`, body, { headers: changeHeader(changeToken) });
  }
  deleteRecord(custId: string, path: string, id: number, changeToken?: string) {
    return this.http.delete<void>(`/api/customer/${custId}/${path}/${id}`, { headers: changeHeader(changeToken) });
  }
  /** Emails a change code to the registered address, or to newEmail when the change sets a new email. */
  sendChangeOtp(custId: string, newEmail: string | null) {
    return this.http.post<ChangeOtpResponse>(`/api/customer/${custId}/change-otp`, newEmail ? { newEmail } : {});
  }
  verifyChangeOtp(custId: string, code: string) {
    return this.http.post<ChangeOtpResponse>(`/api/customer/${custId}/change-otp/verify`, { code });
  }

  // Linking an existing CUSTOMER login to a customer being created (bank officers and admins)
  searchLinkableLogins(q: string) { return this.http.get<LoginOption[]>('/api/staff/logins', { params: { q } }); }
  matchLogin(userId: number, email: string, phone: string) {
    return this.http.post<LoginMatchResult>(`/api/staff/logins/${userId}/match`, { email, phone });
  }
  sendLoginEmailCode(userId: number, email: string) {
    return this.http.post<{ sentTo: string }>(`/api/staff/logins/${userId}/email-code`, { email });
  }
  correctLogin(userId: number, body: { email?: string; code?: string; phone?: string }) {
    return this.http.post<LoginOption>(`/api/staff/logins/${userId}/contact`, body);
  }
  closeLogin(userId: number, reason: string) { return this.http.post<void>(`/api/staff/logins/${userId}/close`, { reason }); }

  countries() { return this.http.get<Country[]>('/api/countries'); }

  // Savings accounts (proxied to fd-service)
  savings(custId?: string) {
    return this.http.get<SavingsSummary>('/savings-accounts', { params: custId ? { custId } : {} });
  }
  openSavings() { return this.http.post<SavingsAccount>('/savings-accounts', {}); }
  savingsTransactions(acctNum: string) { return this.http.get<SavingsTransaction[]>(`/savings-accounts/${acctNum}/transactions`); }
  deposit(acctNum: string, amount: number, remarks: string) {
    return this.http.post<SavingsAccount>(`/savings-accounts/${acctNum}/deposits`, { amount, remarks });
  }
  pendingSavings() { return this.http.get<SavingsAccount[]>('/savings-accounts/pending'); }
  approveSavings(acctNum: string) { return this.http.post<SavingsAccount>(`/savings-accounts/${acctNum}/approve`, {}); }
  rejectSavings(acctNum: string, reason: string) {
    return this.http.post<SavingsAccount>(`/savings-accounts/${acctNum}/reject`, { reason });
  }

  /** The holder asks to close an account (one still waiting for approval is cancelled at once). */
  requestClosure(acctNum: string, reason: string) {
    return this.http.post<SavingsAccount>(`/savings-accounts/${acctNum}/closure`, { reason });
  }
  closureRequests() { return this.http.get<SavingsAccount[]>('/savings-accounts/closure-requests'); }
  closeSavings(acctNum: string, payout: 'CASH' | 'TRANSFER' | null, transferTo: string | null) {
    return this.http.post<SavingsAccount>(`/savings-accounts/${acctNum}/closure/approve`, { payout, transferTo });
  }
  declineClosure(acctNum: string, reason: string) {
    return this.http.post<SavingsAccount>(`/savings-accounts/${acctNum}/closure/decline`, { reason });
  }

  // Product & Pricing module (proxied to product-service)
  products() { return this.http.get<ProductPage>('/api/product', { params: { limit: 200 } }); }
  productRates(code: string) { return this.http.get<ProductRate[]>(`/api/product-rate/product/${code}`); }
  /** Staff only (ADMIN / BANK_OFFICER). product-service rejects overlapping rows and rates outside the product's MIN/MAX_RATE. */
  createProductRate(body: ProductRateRequest) { return this.http.post<ProductRate>('/api/product-rate', body); }
  /** ADMIN only. */
  deleteProductRate(rateId: string) { return this.http.delete<void>(`/api/product-rate/${rateId}`); }
  /** Staff only (ADMIN / BANK_OFFICER): every product's fees in one page. */
  productFees() { return this.http.get<ProductFeePage>('/api/product-fee', { params: { limit: 500 } }); }
  /** Staff only; product-service lets an officer add fees to DRAFT / UNDER_ESTABLISHMENT products only. */
  createProductFee(body: ProductFeeRequest) { return this.http.post<ProductFee>('/api/product-fee', body); }
  /** ADMIN only. */
  deleteProductFee(feeRateId: string) { return this.http.delete<void>(`/api/product-fee/${feeRateId}`); }
  /** Staff only (product-service checks ADMIN / BANK_OFFICER). New products always start as DRAFT. */
  createProduct(body: ProductRequest) { return this.http.post<Product>('/api/product', body); }
  /** Only DRAFT / UNDER_ESTABLISHMENT products can be deleted; ACTIVE ones are withdrawn with changeProductStatus. */
  deleteProduct(code: string) { return this.http.delete<void>(`/api/product/${code}`); }
  changeProductStatus(code: string, status: 'ACTIVE' | 'WITHDRAWN', remarks: string) {
    return this.http.patch<Product>(`/api/product/${code}/status`, null, { params: { STATUS: status, REMARKS: remarks } });
  }

  createStaffUser(body: { username: string; email: string; password: string; role: string }) {
    return this.http.post('/api/auth/users', body);
  }
}
