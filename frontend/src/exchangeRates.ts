// Textele paginii „Cursuri BNR” (DS-p21-exchange-rates, C-002): banda cu ultima încercare de import.
import type { LastImport } from './api';
import { date, dateTime } from './format';

/** 1 curs nou · 2 cursuri noi · 20 de cursuri noi (0 cursuri noi, ca în machetă). */
export function newRates(n: number): string {
  if (n === 1) return '1 curs nou';
  const r = n % 100;
  return n >= 20 && (r === 0 || r >= 20) ? `${n} de cursuri noi` : `${n} cursuri noi`;
}

export type Band = { tone: 'success' | 'danger'; title: string; text: string };

/** Banda de deasupra tabelului; justImported = importul pe care Admin tocmai l-a pornit. */
export function importBand(last: LastImport | null, justImported: boolean): Band | null {
  if (!last) return null;
  const when = `${dateTime(last.at)}, ${last.trigger === 'MANUAL' ? 'manual' : 'automat'}.`;
  if (last.status === 'ERROR') {
    return {
      tone: 'danger',
      title: 'Ultimul import a eșuat',
      text: `${when} BNR nu a răspuns. Importul se reîncearcă singur; cursurile de mai jos rămân valabile.`,
    };
  }
  return {
    tone: 'success',
    title: justImported ? `Import reușit: ${newRates(last.imported)}` : `Ultimul import: reușit, ${newRates(last.imported)}`,
    text: last.latestDate ? `${when} Cel mai nou curs BNR: ${date(last.latestDate)}.` : when,
  };
}
