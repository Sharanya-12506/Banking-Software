export type Role = 'CUSTOMER' | 'BANK_OFFICER' | 'ADMIN';

export interface LoginResponse { token: string; tokenType: string; expiresIn: number; role: Role; }
export interface RegisterResponse { userId: number; username: string; email: string; role: Role; status: string; }
export interface EmailOtpVerificationResponse { verificationToken: string; }
export interface CurrentUser { userId: number; username: string; role: Role; custId: string | null; }

export interface Classification { id: number; type: string; value: string; effectiveDate?: string; }
export interface CustomerCategory { code: string; name: string; rateAdjustment: number; }

/** A typed child record (name, address, contact, proof of ID or identification). */
export interface ChildRecord {
  id: number;
  custId: string;
  classificationId: number;
  classificationType?: string;
  classificationValue?: string;
  value?: string;
  idItem?: string;
  startDate?: string | null;
  endDate?: string | null;
  effectiveDate?: string;
}

export interface CustomerProfile {
  custId: string;
  custType: string;
  fullName: string;
  dateOfBirth?: string;
  gender?: string;
  preferredLanguage?: string;
  status: string;
  /** Why the customer was suspended or closed (staff views). */
  statusReason?: string | null;
  countryOfOrigin?: string;
  currencyCode?: string;
  custCategoryCode?: string;
  effectiveDate?: string;
  loginLinked?: boolean;
  names?: ChildRecord[];
  addresses?: ChildRecord[];
  contacts?: ChildRecord[];
  proofOfIds?: ChildRecord[];
  identifications?: ChildRecord[];
}

export interface CustomerPage {
  content: CustomerProfile[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface Country { name: string; currencyCode: string; }

/** Savings accounts (fd-service /savings-accounts). Amounts arrive already scaled to currencyDecimals. */
export interface SavingsAccount {
  acctNum: string;
  custId: string;
  custName: string;
  productCode: string;
  currencyCode: string;
  currencyDecimals: number;
  balance: number;
  accruedInterest: number;
  baseRate: number;
  interestRate: number;
  rateExtras: string | null;
  status: 'PENDING_APPROVAL' | 'ACTIVE' | 'REJECTED' | 'CLOSURE_REQUESTED' | 'CLOSED';
  openDate: string;
  lastInterestCreditDate: string | null;
  /** The officer/admin who approved or rejected the account, and when. */
  decidedBy: string | null;
  decidedDate: string | null;
  rejectReason: string | null;
  /** The holder's closure request, staff's reason if they declined it, and who closed the account and when. */
  closeRequestedDate: string | null;
  closeRequestReason: string | null;
  closeDeclineReason: string | null;
  closedBy: string | null;
  closedDate: string | null;
}
export interface SavingsSummary { maxAccounts: number; openAccounts: number; accounts: SavingsAccount[]; }
export interface SavingsTransaction {
  id: number;
  type: string;
  drCr: 'D' | 'C';
  amount: number;
  balanceBefore: number;
  balanceAfter: number;
  currencyCode: string;
  txnDate: string;
  txnTs: string;
  ref: string | null;
  remarks: string | null;
}

/** Product & Pricing module (product-service) — field names follow its API. */
export interface Product {
  PRODUCT_CODE: string;
  PRODUCT_NAME: string;
  PRODUCT_TYPE: string;
  CURRENCY: string;
  MIN_AMOUNT?: number;
  MAX_AMOUNT?: number;
  MIN_RATE?: number;
  MAX_RATE?: number;
  DEFAULT_COMPOUNDING_FREQUENCY?: string;
  STATUS: string;
  PRODUCT_ID?: string;
  EFFECTIVE_DATE?: string;
}
export interface ProductPage { items: Product[]; limit: number; offset: number; total: number; }
/** Body of POST /api/product (staff). STATUS is always DRAFT: a product is activated once it has rate rows. */
export interface ProductRequest {
  PRODUCT_CODE: string;
  PRODUCT_ID: string;
  PRODUCT_NAME: string;
  PRODUCT_TYPE: 'SAVINGS' | 'FD';
  CURRENCY: string;
  MIN_AMOUNT: number | null;
  MAX_AMOUNT: number | null;
  MIN_RATE: number | null;
  MAX_RATE: number | null;
  /** How often interest is added to the balance; the FD service needs it for compound interest and the batch. */
  DEFAULT_COMPOUNDING_FREQUENCY: CompoundingFrequency;
  EFFECTIVE_DATE: string;
  STATUS: 'DRAFT';
}
/** The values the FD service understands for FDA_COMPOUND_FREQ (dto/InterestFrequency, periodic ones only). */
export type CompoundingFrequency = 'MONTHLY' | 'QUARTERLY' | 'HALF_YEARLY' | 'ANNUALLY';
export interface ProductRate {
  RATE_ID: string;
  PRODUCT_CODE: string;
  CATEGORY_CODE: string | null;
  MIN_TENURE_MONTHS?: number;
  MAX_TENURE_MONTHS?: number;
  MIN_AMOUNT?: number;
  MAX_AMOUNT?: number;
  BASE_RATE: number;
  ADDITIONAL_RATE_PERCENT?: number;
  EFFECTIVE_RATE?: number;
  EFFECTIVE_DATE?: string;
  EXPIRY_DATE?: string;
}
/** Body of POST /api/product-rate. product-service works out EFFECTIVE_RATE (base + additional) itself. */
export interface ProductRateRequest {
  RATE_ID: string;
  PRODUCT_CODE: string;
  CATEGORY_CODE: string | null;
  MIN_TENURE_MONTHS: number | null;
  MAX_TENURE_MONTHS: number | null;
  MIN_AMOUNT: number | null;
  MAX_AMOUNT: number | null;
  BASE_RATE: number;
  ADDITIONAL_RATE_PERCENT: number | null;
  EFFECTIVE_DATE: string | null;
  EXPIRY_DATE: string | null;
}
/** A product charge (GET /api/product-fee, staff only). A fee is a flat FEE_AMOUNT or a FEE_PERCENT, never both. */
export interface ProductFee {
  FEE_RATE_ID: string;
  PRODUCT_CODE: string;
  /** null: applies to every customer */
  CATEGORY_CODE: string | null;
  FEE_TYPE: string;
  FEE_NAME: string;
  FEE_AMOUNT: number | null;
  FEE_PERCENT: number | null;
  TRIGGER_EVENT: string | null;
  EFFECTIVE_DATE: string | null;
  EXPIRY_DATE: string | null;
}
export interface ProductFeePage { items: ProductFee[]; limit: number; offset: number; total: number; }
/** Body of POST /api/product-fee. Exactly one of FEE_AMOUNT / FEE_PERCENT is set; product-service rejects both. */
export interface ProductFeeRequest {
  FEE_RATE_ID: string;
  PRODUCT_CODE: string;
  CATEGORY_CODE: string | null;
  FEE_TYPE: string;
  FEE_NAME: string;
  FEE_AMOUNT: number | null;
  FEE_PERCENT: number | null;
  TRIGGER_EVENT: string | null;
  EFFECTIVE_DATE: string | null;
  EXPIRY_DATE: string | null;
}

/** /change-otp returns sentTo (masked address); /change-otp/verify returns changeToken. */
export interface ChangeOtpResponse {
  sentTo: string;
  expiresInSeconds?: number | null;
  changeToken?: string | null;
}

export interface ChildRequest {
  classificationId: number;
  value?: string;
  idItem?: string;
  startDate?: string;
  endDate?: string | null;
  effectiveDate?: string;
}

/** An existing CUSTOMER login with no customer profile; email and phone come partly hidden. */
export interface LoginOption { userId: number; username: string; email: string | null; phone: string | null; }

/** How a login's registered email and phone compare with the ones typed for the customer. */
export interface LoginMatchResult {
  login: LoginOption;
  state: 'INCOMPLETE' | 'MATCH' | 'MISMATCH';
  emailMatches: boolean;
  phoneMatches: boolean;
  message: string;
}
