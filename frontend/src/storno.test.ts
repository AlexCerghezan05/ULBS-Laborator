import { describe, expect, it } from 'vitest';
import type { StornoFormLine } from './api';
import { STORNO_MSG, initialQuantities, stornoTotals, toStornoRequest, validateStorno } from './stornoForm';
import { STATUS, statusLabel } from './status';
import { BUCHAREST, cityValid } from './counties';
import { MAX_LINE_NAME, MSG, emptyLine, validate } from './invoiceForm';

const day: StornoFormLine = {
  lineId: 11, position: 1, name: 'Inchiriere masina 1 zi', unit: 'buc', quantity: 3, stornoed: -1, remaining: 2,
  grossUnitPrice: 120, discountPercent: 0, vatRateCode: 'S21', vatPercent: 21, remainingNet: 198.35, remainingVat: 41.65,
};
const reduction: StornoFormLine = {
  lineId: 12, position: 2, name: 'Reducere', unit: 'buc', quantity: -1, stornoed: 0, remaining: -1,
  grossUnitPrice: 20, discountPercent: 0, vatRateCode: 'S21', vatPercent: 21, remainingNet: -16.53, remainingVat: -3.47,
};
const thirds: StornoFormLine = {
  lineId: 13, position: 1, name: 'Ora', unit: 'buc', quantity: 3, stornoed: -2, remaining: 1,
  grossUnitPrice: 10, discountPercent: 0, vatRateCode: 'S21', vatPercent: 21, remainingNet: 8.27, remainingVat: 1.73,
};

describe('storno form (DS-p21-storno-form, D-059)', () => {
  it('starts with everything that remains, as positive quantities (total storno)', () => {
    expect(initialQuantities([day, reduction])).toEqual({ 11: '2', 12: '1' });
  });

  it('rejects more than what remains, negative and non-numeric quantities, and an empty storno', () => {
    expect(validateStorno([day, reduction], { 11: '3', 12: '1' })).toEqual({ 11: STORNO_MSG.over('2') });
    expect(validateStorno([day], { 11: '-1' })).toEqual({ 11: STORNO_MSG.quantity });
    expect(validateStorno([day], { 11: 'x' })).toEqual({ 11: STORNO_MSG.quantity });
    expect(validateStorno([day, reduction], { 11: '0', 12: '0' })).toEqual({ lines: STORNO_MSG.empty });
    expect(validateStorno([day, reduction], { 11: '1,5', 12: '0' })).toEqual({});
  });

  it('computes the storno values from the gross price, and the exact rest for a whole remainder', () => {
    // 1 × 120.00 → −120.00 = −99.17 − 20.83 (D-052)
    expect(stornoTotals([day, reduction], { 11: '1', 12: '0' })).toEqual({ lines: { 11: -120, 12: 0 }, net: -99.17, vat: -20.83, total: -120 });
    // tot restul: exact ce a rămas (−198.35 − 41.65), reducerea se întoarce pozitiv
    expect(stornoTotals([day, reduction], { 11: '2', 12: '1' })).toEqual({ lines: { 11: -240, 12: 20 }, net: -181.82, vat: -38.18, total: -220 });
    // ultima treime ia restul (8.27 + 1.73), nu 8.26 + 1.74
    expect(stornoTotals([thirds], { 13: '1' })).toEqual({ lines: { 13: -10 }, net: -8.27, vat: -1.73, total: -10 });
  });

  it('sends only the lines with a quantity, as text', () => {
    expect(toStornoRequest('2026-11-30', [day, reduction], { 11: '1,5', 12: '0' }))
      .toEqual({ issueDate: '2026-11-30', lines: [{ lineId: 11, quantity: '1.5' }] });
  });
});

describe('status (A1)', () => {
  it('has a word and a tone for every status, never color alone', () => {
    expect(statusLabel('PLATITA')).toBe('Plătită');
    expect(statusLabel('PARTIAL')).toBe('Parțial plătită');
    expect(statusLabel('RESTANTA')).toBe('Restantă');
    expect(statusLabel('STORNATA')).toBe('Stornată');
    expect(statusLabel('NEINCASATA')).toBe('Neîncasată');
    expect(statusLabel('STORNO')).toBe('Storno');
    expect(STATUS.RESTANTA.tone).toBe('danger');
    expect(STATUS.PLATITA.tone).toBe('success');
  });
});

describe('Q-052 and Q-053 (D-060)', () => {
  it('a Bucharest client needs a sector as the city', () => {
    expect(cityValid(BUCHAREST, 'București')).toBe(false);
    expect(cityValid(BUCHAREST, 'SECTOR3')).toBe(true);
    expect(cityValid('RO-SB', 'Sibiu')).toBe(true);
    expect(cityValid('RO-SB', ' ')).toBe(false);
  });

  it('a line name has at most 100 characters', () => {
    const line = { ...emptyLine('buc', 'S21'), name: 'N'.repeat(MAX_LINE_NAME + 1), price: '1' };
    const form = { seriesId: 1, issueDate: '2026-11-30', dueDate: '2026-11-30', currency: 'RON' as const, client: null, lines: [line] };
    expect(validate(form, '2026-11-30')['lines[0].name']).toBe(MSG.nameLong);
    line.name = 'N'.repeat(MAX_LINE_NAME);
    expect(validate(form, '2026-11-30')['lines[0].name']).toBeUndefined();
  });
});
