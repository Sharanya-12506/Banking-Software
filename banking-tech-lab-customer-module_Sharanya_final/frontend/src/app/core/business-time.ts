import { computed, signal } from '@angular/core';

/**
 * The one "now" for the whole portal: the FD business clock (GET /business-clock), the same clock every ManiVault
 * service follows. It is the real clock plus an offset that only grows: moving the business date forward starts
 * the new day at 00:00:00 and it ticks on from there. Read once before the app starts, then every few seconds, so a
 * time-travel jump on FD operations reaches every page. Until the first read succeeds it is the browser's clock.
 */
const REFRESH_MS = 3000;
/** Ignore offset changes smaller than this: they're request latency, not a clock move. */
const JITTER_MS = 1000;

const offsetMs = signal(0);
const tick = signal(Date.now());

/** The current business date and time. */
function businessDate(): Date {
  tick();
  return new Date(Date.now() + offsetMs());
}

/** Today's business date, YYYY-MM-DD. */
export function today(): string {
  return localDate(businessDate());
}

/** "YYYY-MM-DD HH:MM:SS" on the business clock, ticking every second (for the top bar). */
export const businessNow = computed(() => {
  const t = businessDate();
  return `${localDate(t)} ${pad(t.getHours())}:${pad(t.getMinutes())}:${pad(t.getSeconds())}`;
});

/** Takes a clock the page has just read or moved (its businessDateTime), so the change shows at once. */
export function setBusinessDateTime(businessDateTime: string | undefined): void {
  if (!businessDateTime) return;
  // "2026-10-28T00:00:00.123456" is local time; Date wants at most milliseconds
  const at = new Date(businessDateTime.slice(0, 23)).getTime();
  if (Number.isNaN(at)) return;
  const offset = at - Date.now();
  if (Math.abs(offset - offsetMs()) >= JITTER_MS) offsetMs.set(offset);
}

/** App initializer: waits for the first read (so pages start on the right date), then keeps it fresh. */
export async function startBusinessClock(): Promise<void> {
  await refresh();
  setInterval(refresh, REFRESH_MS);
  setInterval(() => tick.set(Date.now()), 1000);
}

async function refresh(): Promise<void> {
  try {
    const res = await fetch('/business-clock');
    if (res.ok) setBusinessDateTime((await res.json())?.businessDateTime);
  } catch {
    // FD service not reachable: keep the last known offset
  }
}

function localDate(d: Date): string {
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

function pad(n: number): string {
  return String(n).padStart(2, '0');
}
