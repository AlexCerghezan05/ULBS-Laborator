// Rapoartele CSV (D-064) și fișierul Excel cu amândouă (D-073) (DS-p21-reports, C-002): perioada, validarea ei, căile de descărcare și
// cine le vede (Admin și Contabil, D-012).
import type { Role } from './api';

export type Period = { from: string; to: string };
export type ReportKind = 'sales-journal' | 'payments' | 'xlsx';
export type PeriodError = { field: 'from' | 'to'; message: string };

/** Luna curentă, de la prima zi până azi (today: AAAA-LL-ZZ, ziua firmei). */
export function defaultPeriod(today: string): Period {
  return { from: `${today.slice(0, 8)}01`, to: today };
}

/** Ambele date obligatorii; „De la” nu e după „Până la” (aceleași reguli ca serverul). */
export function validatePeriod(p: Period): PeriodError | null {
  if (!p.from) return { field: 'from', message: 'Alegeți data de început.' };
  if (!p.to) return { field: 'to', message: 'Alegeți data de sfârșit.' };
  if (p.from > p.to) return { field: 'from', message: '„De la” nu poate fi după „Până la”.' };
  return null;
}

export function reportPath(kind: ReportKind, p: Period): string {
  return `/api/reports/${kind}?${new URLSearchParams({ from: p.from, to: p.to })}`;
}

export function reportFileName(kind: ReportKind, p: Period): string {
  if (kind === 'xlsx') return `rapoarte_${p.from}_${p.to}.xlsx`;
  return `${kind === 'sales-journal' ? 'jurnal_vanzari' : 'incasari'}_${p.from}_${p.to}.csv`;
}

export const canSeeReports = (role: Role | undefined): boolean => role === 'ADMIN' || role === 'CONTABIL';
