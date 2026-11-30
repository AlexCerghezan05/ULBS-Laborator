import { describe, expect, it } from 'vitest';
import type { LastImport } from './api';
import { importBand, newRates } from './exchangeRates';

const ok: LastImport = { at: '2026-11-30T13:45:00+02:00', trigger: 'AUTO', status: 'OK', imported: 0, latestDate: '2026-11-27', message: null };

describe('newRates', () => {
  it('writes the count in Romanian (mock states „Listă” and „Import manual reușit”)', () => {
    expect(newRates(0)).toBe('0 cursuri noi');
    expect(newRates(1)).toBe('1 curs nou');
    expect(newRates(2)).toBe('2 cursuri noi');
    expect(newRates(19)).toBe('19 cursuri noi');
    expect(newRates(20)).toBe('20 de cursuri noi');
    expect(newRates(101)).toBe('101 cursuri noi');
  });
});

describe('importBand', () => {
  it('shows the last automatic run, also when nothing was new', () => {
    expect(importBand(ok, false)).toEqual({
      tone: 'success',
      title: 'Ultimul import: reușit, 0 cursuri noi',
      text: '30.11.2026, 13:45, automat. Cel mai nou curs BNR: 27.11.2026.',
    });
  });

  it('confirms the import the Admin just ran', () => {
    const last: LastImport = { ...ok, at: '2026-11-30T10:12:00+02:00', trigger: 'MANUAL', imported: 20 };
    expect(importBand(last, true)).toEqual({
      tone: 'success',
      title: 'Import reușit: 20 de cursuri noi',
      text: '30.11.2026, 10:12, manual. Cel mai nou curs BNR: 27.11.2026.',
    });
  });

  it('explains a failed run and keeps the rates valid', () => {
    const last: LastImport = { ...ok, at: '2026-11-30T13:15:00+02:00', status: 'ERROR', latestDate: null, message: 'BNR_UNAVAILABLE' };
    expect(importBand(last, false)).toEqual({
      tone: 'danger',
      title: 'Ultimul import a eșuat',
      text: '30.11.2026, 13:15, automat. BNR nu a răspuns. Importul se reîncearcă singur; cursurile de mai jos rămân valabile.',
    });
  });

  it('shows nothing before the first run', () => {
    expect(importBand(null, false)).toBeNull();
  });
});
