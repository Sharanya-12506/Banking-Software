import { SavingsAccount } from './models';

/** "PENDING_APPROVAL" -> "Pending approval", "ACTIVE" -> "Active". */
export function savingsStatusText(status: SavingsAccount['status']): string {
  const text = status.toLowerCase().replace(/_/g, ' ');
  return text.charAt(0).toUpperCase() + text.slice(1);
}

/** The .chip colour class from styles.css: green active, amber waiting on the bank, red rejected/closed. */
export function savingsStatusChip(status: SavingsAccount['status']): string {
  return status === 'ACTIVE' ? 'ACTIVE' : status === 'PENDING_APPROVAL' || status === 'CLOSURE_REQUESTED' ? 'PENDING' : 'CLOSED';
}
