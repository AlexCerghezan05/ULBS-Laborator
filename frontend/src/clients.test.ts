import { describe, expect, it } from 'vitest';
import { checkClient, checkProduct, clientFormOf, validCif, validCnp } from './clients';

describe('validCif (cifra de control, D-069, aceeași regulă ca serverul)', () => {
  it('accepts CIFs with the right control digit, with or without RO and spaces', () => {
    for (const c of ['12345674', 'RO12345674', 'ro 1234 5674', '76543210', '31228', '108', '1234567897']) expect(validCif(c), c).toBe(true);
  });
  it('rejects a wrong control digit or format', () => {
    for (const c of ['12345678', 'RO12345675', '1', '12345678901', 'RO', '12A45674', '']) expect(validCif(c), c).toBe(false);
  });
});

describe('validCnp', () => {
  it('accepts CNPs with the right control digit', () => {
    for (const c of ['1850101320017', '2960215400128', '5000101123457']) expect(validCnp(c), c).toBe(true);
  });
  it('accepts 0000000000000, the ANAF convention for a person without CNP (D-069)', () => {
    expect(validCnp('0000000000000')).toBe(true);
    const pf = { type: 'PF' as const, name: 'Pasager Exemplu', cif: '', regCom: '', cnp: '0000000000000', address: 'Bucuresti', city: 'SECTOR1', countyCode: 'RO-B', email: '' };
    expect(checkClient(pf)).toEqual({});
  });
  it('rejects a wrong control digit or format', () => {
    for (const c of ['1850101320014', '185010132001', '18501013200170', '185010132001A']) expect(validCnp(c), c).toBe(false);
  });
});

describe('checkClient', () => {
  const pj = { type: 'PJ' as const, name: 'CLIENT S.R.L.', cif: 'RO12345674', regCom: '', cnp: '', address: 'Str. A 1', city: 'Sibiu', countyCode: 'RO-SB', email: '' };
  it('accepts a valid company', () => {
    expect(checkClient(pj)).toEqual({});
  });
  it('explains a wrong control digit', () => {
    expect(checkClient({ ...pj, cif: 'RO12345678' }).cif).toMatch(/cifra de control/);
    expect(checkClient({ ...pj, cif: '12A' }).cif).toMatch(/2–10 cifre/);
  });
  it('checks the CNP of a person only when it is filled in', () => {
    const pf = { ...pj, type: 'PF' as const, cif: '' };
    expect(checkClient(pf)).toEqual({});
    expect(checkClient({ ...pf, cnp: '1850101320014' }).cnp).toMatch(/cifra de control/);
    expect(checkClient({ ...pf, cnp: '1850101320017' })).toEqual({});
  });
  it('needs a sector in Bucharest and names every wrong field', () => {
    const e = checkClient({ ...pj, name: ' ', address: '', city: 'Bucuresti', countyCode: 'RO-B', email: 'fara-arond' });
    expect(Object.keys(e)).toEqual(['name', 'address', 'city', 'email']);
  });
});

describe('clientFormOf', () => {
  it('fills the form from a saved client, with empty text for missing values', () => {
    const f = clientFormOf({ id: 1, type: 'PF', name: 'Ion', cif: null, regCom: null, cnp: null, address: 'A', city: 'B', countyCode: 'RO-SB', email: null, active: true });
    expect(f).toEqual({ type: 'PF', name: 'Ion', cif: '', regCom: '', cnp: '', address: 'A', city: 'B', countyCode: 'RO-SB', email: '' });
  });
});

describe('checkProduct (D-031, D-055)', () => {
  const ok = { name: 'Închiriere', unit: 'buc', price: '360,00', vatRateCode: 'S21' };
  it('accepts a gross price with a comma and up to 4 decimals', () => {
    expect(checkProduct(ok)).toEqual({});
    expect(checkProduct({ ...ok, price: '4.8400' })).toEqual({});
  });
  it('rejects a negative price, too many decimals and empty fields', () => {
    expect(checkProduct({ ...ok, price: '-5' }).price).toBeDefined();
    expect(checkProduct({ ...ok, price: '1,00001' }).price).toBeDefined();
    expect(Object.keys(checkProduct({ name: ' ', unit: '', price: '', vatRateCode: '' }))).toEqual(['name', 'unit', 'price', 'vatRateCode']);
  });
});
