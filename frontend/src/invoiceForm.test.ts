import { describe, expect, it } from 'vitest';
import { ApiError, type Client } from './api';
import { MSG, emptyLine, errorField, errorMessage, toRequest, validate, completeLines, type FormState } from './invoiceForm';

const client: Client = {
  id: 7, type: 'PFA', name: 'CLIENT EXEMPLU PERSOANA FIZICA AUTORIZATA', cif: '76543210', regCom: null, cnp: null,
  address: 'Str. Fictiva, Nr.2', city: 'Sibiu', countyCode: 'RO-SB', email: null, active: true,
};

function form(overrides: Partial<FormState> = {}): FormState {
  return {
    seriesId: 1,
    issueDate: '2026-11-30',
    dueDate: '2026-11-30',
    currency: 'RON',
    client,
    lines: [{ ...emptyLine('buc', 'S21'), name: 'Inchiriere masina 7 zile', price: '360,00' }],
    ...overrides,
  };
}

describe('validate', () => {
  it('accepts S1', () => {
    expect(validate(form(), '2026-11-30')).toEqual({});
  });

  it('names the missing client, the due date before the issue date and the zero quantity (mock state „Eroare de validare”)', () => {
    const f = form({ client: null, dueDate: '2026-11-29' });
    f.lines[0].quantity = '0';
    expect(validate(f, '2026-11-30')).toEqual({
      client: MSG.client,
      dueDate: 'Termenul de plată este înaintea datei emiterii. Alegeți 30.11.2026 sau o dată ulterioară.',
      'lines[0].quantity': MSG.quantity,
    });
  });

  it('refuses an issue date after today', () => {
    expect(validate(form({ issueDate: '2026-12-01', dueDate: '2026-12-01' }), '2026-11-30').issueDate)
      .toBe('Data emiterii nu poate fi după azi. Alegeți 30.11.2026 sau o dată anterioară.');
  });

  it('accepts the reduction line of S5 and refuses it with a discount (D-049)', () => {
    const f = form();
    f.lines.push({ ...emptyLine('buc', 'S21'), name: 'Reducere', quantity: '-1', price: '1.70' });
    expect(validate(f, '2026-11-30')).toEqual({});
    f.lines[1].discount = '10';
    expect(validate(f, '2026-11-30')['lines[1].discountPercent']).toBe(MSG.reductionDiscount);
  });

  it('checks the decimals of the price, the quantity and the discount (D-031)', () => {
    const f = form();
    f.lines[0] = { ...f.lines[0], price: '1.00001', quantity: '1.23456', discount: '10.555' };
    expect(validate(f, '2026-11-30')).toEqual({
      'lines[0].grossUnitPrice': MSG.price,
      'lines[0].quantity': MSG.quantityDecimals,
      'lines[0].discountPercent': MSG.discount,
    });
  });

  it('needs at least one line, a name and a unit', () => {
    expect(validate(form({ lines: [] }), '2026-11-30')).toEqual({ lines: MSG.noLines });
    const f = form();
    f.lines[0] = { ...f.lines[0], name: '  ', unit: '' };
    expect(validate(f, '2026-11-30')).toEqual({ 'lines[0].name': MSG.name, 'lines[0].unit': MSG.unit });
  });
});

describe('toRequest', () => {
  it('sends the decimals as written, with a dot, and the client id', () => {
    expect(toRequest(form())).toEqual({
      seriesId: 1, clientId: 7, issueDate: '2026-11-30', dueDate: '2026-11-30',
      lines: [{ productId: null, name: 'Inchiriere masina 7 zile', unit: 'buc', quantity: '1', grossUnitPrice: '360.00', discountPercent: '0', vatRateCode: 'S21' }],
    });
  });

  it('sends an empty due date as null (D-016: the server uses the issue date)', () => {
    expect(toRequest(form({ dueDate: '' })).dueDate).toBeNull();
  });

  it('previews only the complete lines', () => {
    const f = form();
    f.lines.push(emptyLine('buc', 'S21'));
    expect(completeLines(f)).toHaveLength(1);
  });
});

describe('server errors', () => {
  const label = (code: string) => (code === 'S21' ? '21%' : code);

  it('maps the field of a VALIDATION error and the issue date errors', () => {
    expect(errorField(new ApiError(422, 'VALIDATION', { error: 'VALIDATION', field: 'clientId' }))).toBe('client');
    expect(errorField(new ApiError(422, 'VALIDATION', { error: 'VALIDATION', field: 'lines[1].quantity' }))).toBe('lines[1].quantity');
    expect(errorField(new ApiError(422, 'ISSUE_DATE_BEFORE_LAST'))).toBe('issueDate');
    expect(errorField(new ApiError(422, 'VAT_ROUNDING_TOLERANCE'))).toBeNull();
  });

  it('explains BR-CO-17 with the rate label', () => {
    const msg = errorMessage(new ApiError(422, 'VAT_ROUNDING_TOLERANCE', { error: 'VAT_ROUNDING_TOLERANCE', vatRateCode: 'S21' }),
      form(), '2026-11-30', label);
    expect(msg).toContain('cota 21%');
    expect(msg).toContain('BR-CO-17');
  });

  it('has a text for every code of C-002 and for a network error', () => {
    for (const code of ['TOTAL_NEGATIVE', 'VAT_EXEMPT_UNSUPPORTED', 'ROUNDING_RULE_UNSUPPORTED', 'COMPANY_NOT_VAT_PAYER',
      'COMPANY_MISSING', 'ISSUE_DATE_IN_FUTURE', 'ISSUE_DATE_BEFORE_LAST', 'FORBIDDEN']) {
      expect(errorMessage(new ApiError(422, code), form(), '2026-11-30', label)).not.toMatch(/Încercați din nou\.$/);
    }
    expect(errorMessage(new TypeError('fetch'), form(), '2026-11-30', label)).toContain('Serverul nu a răspuns');
  });
});

describe('currency (D-008)', () => {
  const label = (code: string) => code;

  it('sends EUR and USD, and leaves RON to the server default', () => {
    expect(toRequest(form({ currency: 'EUR' })).currency).toBe('EUR');
    expect(toRequest(form({ currency: 'USD' })).currency).toBe('USD');
    expect('currency' in toRequest(form())).toBe(false);
  });

  it('explains a missing BNR rate and an unknown currency', () => {
    expect(errorMessage(new ApiError(409, 'EXCHANGE_RATE_MISSING'), form({ currency: 'EUR' }), '2026-11-30', label))
      .toBe(MSG.rateMissing('EUR'));
    expect(MSG.rateMissing('EUR')).toContain('Cursuri BNR');
    expect(errorMessage(new ApiError(422, 'VALIDATION', { error: 'VALIDATION', field: 'currency' }), form(), '2026-11-30', label))
      .toBe(MSG.currency);
  });
});
