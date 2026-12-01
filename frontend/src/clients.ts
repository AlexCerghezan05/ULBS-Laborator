// Ecranele Clienți și Produse (DS-p21-clients, DS-p21-products) și dialogul „Client nou” din factură:
// verificările din formular, aceleași ca pe server (C-002). Cifra de control a CIF-ului (cheia
// 753217532) și a CNP-ului (cheia 279146358279), D-069. Serverul verifică oricum tot.
import type { Client, ClientType } from './api';
import { BUCHAREST, cityValid } from './counties';
import { decimal, decimalPlaces } from './format';

export type Errors<K extends string> = Partial<Record<K, string>>;

const sumWith = (digits: string, key: string) => [...digits].reduce((s, d, i) => s + Number(d) * Number(key[i]), 0);

/** CIF-ul ca îl trimite formularul: fără spații, RO cu majuscule. */
export const normalizeCif = (cif: string): string => cif.replace(/\s/g, '').toUpperCase();

export function validCif(raw: string): boolean {
  const cif = normalizeCif(raw);
  if (!/^(RO)?[0-9]{2,10}$/.test(cif)) return false;
  const digits = cif.replace(/^RO/, '');
  const base = digits.slice(0, -1).padStart(9, '0');
  return (sumWith(base, '753217532') * 10) % 11 % 10 === Number(digits.at(-1));
}

/** Convenția ANAF pentru persoana fizică fără CNP (D-019); acceptată explicit (D-069). */
export const NO_CNP = '0000000000000';

export function validCnp(cnp: string): boolean {
  if (!/^[0-9]{13}$/.test(cnp)) return false;
  if (cnp === NO_CNP) return true;
  const r = sumWith(cnp.slice(0, 12), '279146358279') % 11;
  return (r === 10 ? 1 : r) === Number(cnp[12]);
}

export const TYPE_LABEL: Record<ClientType, string> = { PJ: 'Persoană juridică', PFA: 'PFA', PF: 'Persoană fizică' };

export type ClientForm = {
  type: ClientType; name: string; cif: string; regCom: string; cnp: string; address: string; city: string; countyCode: string; email: string;
};
export type ClientField = Exclude<keyof ClientForm, 'type'>;

export const EMPTY_CLIENT: ClientForm = { type: 'PJ', name: '', cif: '', regCom: '', cnp: '', address: '', city: '', countyCode: '', email: '' };

export const clientFormOf = (c: Client): ClientForm => ({
  type: c.type, name: c.name, cif: c.cif ?? '', regCom: c.regCom ?? '', cnp: c.cnp ?? '', address: c.address, city: c.city,
  countyCode: c.countyCode, email: c.email ?? '',
});

export const CLIENT_MSG: Record<ClientField | 'sector' | 'cifControl' | 'cnpControl', string> = {
  name: 'Scrieți denumirea clientului.',
  cif: 'Introduceți CIF-ul: 2–10 cifre, cu sau fără RO.',
  cifControl: 'CIF-ul nu e valid: cifra de control nu se potrivește. Verificați cifrele.',
  regCom: 'Reg. com. are cel mult 32 de caractere.',
  cnp: 'CNP-ul are 13 cifre. Lăsați câmpul gol dacă nu îl aveți.',
  cnpControl: 'CNP-ul nu e valid: cifra de control nu se potrivește. Verificați cifrele.',
  address: 'Scrieți adresa.',
  city: 'Scrieți orașul.',
  sector: 'Alegeți sectorul: în București, e-Factura cere sectorul ca localitate.',
  countyCode: 'Alegeți județul.',
  email: 'Introduceți un email valid sau lăsați câmpul gol.',
};

/** Erorile în ordinea câmpurilor din formular, ca focusul să meargă pe primul câmp greșit. */
export function checkClient(v: ClientForm): Errors<ClientField> {
  const e: Errors<ClientField> = {};
  const company = v.type !== 'PF';
  if (!v.name.trim()) e.name = CLIENT_MSG.name;
  if (company) {
    if (!/^(RO)?[0-9]{2,10}$/.test(normalizeCif(v.cif))) e.cif = CLIENT_MSG.cif;
    else if (!validCif(v.cif)) e.cif = CLIENT_MSG.cifControl;
    if (v.regCom.trim().length > 32) e.regCom = CLIENT_MSG.regCom;
  } else if (v.cnp.trim()) {
    if (!/^[0-9]{13}$/.test(v.cnp.trim())) e.cnp = CLIENT_MSG.cnp;
    else if (!validCnp(v.cnp.trim())) e.cnp = CLIENT_MSG.cnpControl;
  }
  if (!v.address.trim()) e.address = CLIENT_MSG.address;
  if (!cityValid(v.countyCode, v.city)) e.city = v.countyCode === BUCHAREST ? CLIENT_MSG.sector : CLIENT_MSG.city;
  if (!v.countyCode) e.countyCode = CLIENT_MSG.countyCode;
  if (v.email.trim() && !/^[^@\s]+@[^@\s]+$/.test(v.email.trim())) e.email = CLIENT_MSG.email;
  return e;
}

export type ProductForm = { name: string; unit: string; price: string; vatRateCode: string };
export type ProductField = keyof ProductForm;

export const PRODUCT_MSG: Record<ProductField | 'duplicate', string> = {
  name: 'Scrieți denumirea produsului sau serviciului.',
  unit: 'Scrieți unitatea de măsură (cel mult 16 caractere).',
  price: 'Prețul e un număr pozitiv, cu cel mult 4 zecimale.',
  vatRateCode: 'Alegeți cota de TVA.',
  duplicate: 'Există deja un produs cu această denumire. Căutați-l în listă și editați-l.',
};

export function checkProduct(v: ProductForm): Errors<ProductField> {
  const e: Errors<ProductField> = {};
  if (!v.name.trim() || v.name.trim().length > 300) e.name = PRODUCT_MSG.name;
  if (!v.unit.trim() || v.unit.trim().length > 16) e.unit = PRODUCT_MSG.unit;
  const p = decimal(v.price);
  if (p === null || p.startsWith('-') || decimalPlaces(p) > 4) e.price = PRODUCT_MSG.price;
  if (!v.vatRateCode) e.vatRateCode = PRODUCT_MSG.vatRateCode;
  return e;
}
