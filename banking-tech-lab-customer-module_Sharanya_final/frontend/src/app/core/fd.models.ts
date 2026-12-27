/** Shapes of the FD accounts service (fdservice, port 8081), as the API returns them. */
export type FdAccountStatus = 'ACTIVE' | 'MATURED' | 'CLOSED' | string;
/** What the FD service accepts: pay the maturity amount out, or renew the deposit. */
export type MaturityInstruction = 'PAYOUT' | 'RENEW' | string;

export interface FdAccountSummary {
  fdaId: string;
  acctNum: string;
  status: FdAccountStatus;
  principalBal: number;
  matDt: string;
  productCode: string;
  custNameSnap: string;
}

export interface FdAccount {
  fdaId: string;
  acctNum: string;
  custId: string;
  productCode: string;
  rateId: string;
  categoryCd: string | null;
  currencyCode: string;
  principalAmt: number;
  principalBal: number;
  accruedIntAmt: number;
  intRt: number;
  interestType: string;
  compoundFreq: string | null;
  payoutFreq: string | null;
  dayCountConv: string | null;
  tenureMonths: number;
  openDt: string;
  valueDt: string;
  matDt: string;
  matAmt: number;
  matInstruction: MaturityInstruction;
  status: FdAccountStatus;
  closureDt: string | null;
  lastAccrualDt: string | null;
  lastCaptlzDt: string | null;
  custNameSnap: string;
  prdNameSnap: string;
  ccyDecimals: number;
}

export interface FdTransaction {
  fdtId: number;
  txnType: string;
  drCr: string;
  amt: number;
  balAfter: number;
  ccyCd: string;
  txnDt: string;
  remarks: string | null;
}

export interface FdPage<T> {
  content: T[];
  totalElements: number;
  page: number;
  size: number;
}

export interface WithdrawalQuote {
  withdrawalDate: string;
  interestEarned: number;
  finalInterest: number;
  penaltyApplied: number;
  withdrawalAmount: number;
}

export interface WithdrawalResult {
  status: string;
  message: string;
  withdrawalDate: string;
  interestEarned: number;
  finalInterest: number;
  penaltyApplied: number;
  withdrawalAmount: number;
  account: FdAccount;
}

export interface CreateFdAccountRequest {
  custId: string;
  productCode: string;
  principal: number;
  tenureMonths: number;
  /** Optional and ignored: the server works the rate out from the customer's profile. */
  rateId?: string;
  currencyCode?: string;
  interestType?: string;
  compoundingFreq?: string;
  payoutFreq?: string;
  maturityInstruction?: MaturityInstruction;
  initialRoles: { custId: string; roleType: string; isPrimary: boolean }[];
  /** SAVINGS debits fundingAccountNum (on approval, for a customer's request); EXTERNAL or omitted = paid in separately. */
  fundingSource?: 'SAVINGS' | 'EXTERNAL';
  fundingAccountNum?: string;
  /** Receives payouts; when omitted, the customer's first savings account in the FD's currency. */
  payoutAccountNum?: string;
}

/** GET /fd-accounts/rate-quote: the GENERAL rate plus every category extra the customer qualifies for, capped. */
export interface RateQuote {
  custId: string; productCode: string; principal: number; tenureMonths: number; asOf: string;
  baseRateId: string; baseRate: number; extras: Record<string, number>; uncappedRate: number;
  maxRate: number | null; maxRateApplied: boolean; effectiveRate: number;
}

/** A customer's request to open an FD (/fd-open-requests). fdaId / fdAcctNum are set once staff approve it. */
export interface FdOpenRequest {
  requestId: number; custId: string; productCode: string; rateId: string; principal: number;
  currencyCode: string | null; tenureMonths: number; fundingSource: 'SAVINGS' | 'EXTERNAL'; fundingAccountNum: string | null;
  payoutAccountNum: string | null; maturityInstruction: string | null;
  status: 'PENDING_APPROVAL' | 'APPROVED' | 'REJECTED' | 'CANCELLED';
  requestedBy: string; requestedAt: string; requestedDate: string; decidedBy: string | null; decidedAt: string | null;
  rejectReason: string | null; fdaId: string | null; fdAcctNum: string | null;
}

// ---- Operations and reports (FD service) ----

export interface BusinessClock {
  businessDate: string;
  previousBusinessDate: string | null;
  eodStatus: string | null;
  lastEodTs: string | null;
  businessDateTime?: string;
}

export interface BatchRun {
  fdjbId: number;
  jobName: string;
  businessDt: string;
  status: string;
  readCnt: number;
  writeCnt: number;
  skipCnt: number;
  endTs: string | null;
  errorMsg: string | null;
}

export interface GlAccount {
  glCd: string;
  name: string;
  type: string;
  currencyCode: string;
  currentBalance: number;
}

export interface InterestPreview {
  principal: number;
  rate: number;
  days: number;
  dayCountConvention: string;
  interestAmount: number;
  interestPaidOut: number;
  maturityValue: number;
  currencyCode: string;
}

/** One product's row in the FD summary report (Lab L21). */
export interface ProductSummary {
  productCode: string;
  totalAccounts: number;
  activeAccounts: number;
  activePrincipal: number;
  activeAccruedInterest: number;
}

/** One line of a customer's FD portfolio (Lab L21). */
export interface PortfolioLine {
  acctNum: string;
  productCode: string;
  currency: string;
  status: string;
  principal: number;
  accruedInterest: number;
  openDate: string;
  maturityDate: string;
}
