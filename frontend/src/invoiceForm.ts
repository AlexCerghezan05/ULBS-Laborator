// Starea, validarea și textele formularului de factură (DS-p21-invoice-form, C-002). Funcții pure,
// testate cu Vitest; calculul sumelor îl face serverul (POST /api/invoices/preview, D-052).
import { ApiError, type Client, type Currency, type InvoiceRequest } from './api';
import { date, decimal, decimalPlaces } from './format';

export type FormLine = {
  key: number;
  productId: number | null;
  name: string;
  unit: string;
  quantity: string;
  price: string;
  discount: string;
  vatRateCode: string;
  open: boolean;
};

export type FormState = {
  seriesId: number | null;
  issueDate: string;
  dueDate: string;
  /** D-008: la EUR/USD, cursul BNR din ziua bancară precedentă emiterii. */
  currency: Currency;
  client: Client | null;
  lines: FormLine[];
};

/** Erorile, după câmp: client, issueDate, dueDate, lines, lines[0].quantity … (aceleași nume ca în C-002). */
export type Errors = Record<string, string>;

/** D-060 (Q-053): CIUS-RO acceptă cel mult 100 de caractere la numele articolului (BR-RO-L100). */
export const MAX_LINE_NAME = 100;

export const MSG = {
  client: 'Alegeți clientul. Căutați după denumire sau CIF.',
  issueDate: 'Alegeți data emiterii.',
  issueFuture: (today: string) => `Data emiterii nu poate fi după azi. Alegeți ${date(today)} sau o dată anterioară.`,
  issueBeforeLast: 'Data emiterii este înaintea ultimei facturi din serie. Alegeți data ultimei facturi sau o dată ulterioară.',
  dueBefore: (issue: string) => `Termenul de plată este înaintea datei emiterii. Alegeți ${date(issue)} sau o dată ulterioară.`,
  noLines: 'Adăugați cel puțin o linie.',
  name: 'Scrieți denumirea produsului sau serviciului.',
  nameLong: `Denumirea are cel mult ${MAX_LINE_NAME} de caractere: e-Factura nu acceptă mai mult. Scurtați textul.`,
  unit: 'Completați U.M. (de exemplu, buc).',
  quantity: 'Introduceți o cantitate diferită de 0. O reducere are cantitatea negativă.',
  quantityDecimals: 'Cantitatea are cel mult 4 zecimale.',
  price: 'Introduceți prețul cu TVA: un număr pozitiv, cu cel mult 4 zecimale.',
  discount: 'Introduceți un discount între 0 și 100, cu cel mult 2 zecimale.',
  reductionDiscount: 'O linie de reducere (cantitate negativă) are discount 0%.',
  vatRate: 'Alegeți cota de TVA.',
  series: 'Alegeți seria.',
  currency: 'Alegeți moneda: RON, EUR sau USD.',
  rateMissing: (currency: string) =>
    `Nu există niciun curs BNR pentru ${currency} înainte de data emiterii. Importați cursurile în „Cursuri BNR” sau alegeți RON.`,
};

let nextKey = 1;

export function emptyLine(defaultUnit: string, vatRateCode: string): FormLine {
  return { key: nextKey++, productId: null, name: '', unit: defaultUnit, quantity: '1', price: '', discount: '0', vatRateCode, open: false };
}

function checkLine(l: FormLine, i: number, errors: Errors) {
  const f = `lines[${i}].`;
  if (!l.name.trim()) errors[f + 'name'] = MSG.name;
  else if (l.name.trim().length > MAX_LINE_NAME) errors[f + 'name'] = MSG.nameLong;
  if (!l.unit.trim()) errors[f + 'unit'] = MSG.unit;
  const q = decimal(l.quantity);
  if (q === null || Number(q) === 0) errors[f + 'quantity'] = MSG.quantity;
  else if (decimalPlaces(q) > 4) errors[f + 'quantity'] = MSG.quantityDecimals;
  const p = decimal(l.price);
  if (p === null || Number(p) < 0 || decimalPlaces(p) > 4) errors[f + 'grossUnitPrice'] = MSG.price;
  const d = decimal(l.discount === '' ? '0' : l.discount);
  if (d === null || Number(d) < 0 || Number(d) > 100 || decimalPlaces(d) > 2) errors[f + 'discountPercent'] = MSG.discount;
  else if (q !== null && Number(q) < 0 && Number(d) !== 0) errors[f + 'discountPercent'] = MSG.reductionDiscount;
  if (!l.vatRateCode) errors[f + 'vatRateCode'] = MSG.vatRate;
}

/** Validarea de dinainte de emitere; serverul verifică din nou tot (C-002). Datele sunt AAAA-LL-ZZ. */
export function validate(form: FormState, today: string): Errors {
  const errors: Errors = {};
  if (form.seriesId === null) errors.seriesId = MSG.series;
  if (!form.issueDate) errors.issueDate = MSG.issueDate;
  else if (form.issueDate > today) errors.issueDate = MSG.issueFuture(today);
  if (form.issueDate && form.dueDate && form.dueDate < form.issueDate) errors.dueDate = MSG.dueBefore(form.issueDate);
  if (!form.client) errors.client = MSG.client;
  if (form.lines.length === 0) errors.lines = MSG.noLines;
  form.lines.forEach((l, i) => checkLine(l, i, errors));
  return errors;
}

/** Doar liniile complete, pentru previzualizarea totalurilor în timp ce se scrie. */
export function completeLines(form: FormState): FormLine[] {
  return form.lines.filter((l, i) => {
    const e: Errors = {};
    checkLine(l, i, e);
    return Object.keys(e).length === 0;
  });
}

function lineRequest(l: FormLine) {
  return {
    productId: l.productId,
    name: l.name.trim(),
    unit: l.unit.trim(),
    quantity: decimal(l.quantity) ?? l.quantity,
    grossUnitPrice: decimal(l.price) ?? l.price,
    discountPercent: decimal(l.discount === '' ? '0' : l.discount) ?? l.discount,
    vatRateCode: l.vatRateCode,
  };
}

export function toRequest(form: FormState, lines: FormLine[] = form.lines): InvoiceRequest {
  return {
    seriesId: form.seriesId ?? 0,
    clientId: form.client?.id ?? null,
    issueDate: form.issueDate,
    dueDate: form.dueDate || null,
    lines: lines.map(lineRequest),
    // RON e implicit pe server (C-002).
    ...(form.currency !== 'RON' ? { currency: form.currency } : {}),
  };
}

/** Textul pentru un câmp întors de server cu 422 VALIDATION. */
export function fieldMessage(field: string, form: FormState): string {
  if (field === 'clientId') return MSG.client;
  if (field === 'dueDate') return MSG.dueBefore(form.issueDate);
  if (field === 'issueDate') return MSG.issueDate;
  if (field === 'seriesId') return MSG.series;
  if (field === 'currency') return MSG.currency;
  if (field === 'lines') return MSG.noLines;
  const m = /^lines\[(\d+)\]\.(\w+)$/.exec(field);
  if (m && m[2] === 'name' && (form.lines[Number(m[1])]?.name.trim().length ?? 0) > MAX_LINE_NAME) return MSG.nameLong;
  const byLineField: Record<string, string> = {
    name: MSG.name, unit: MSG.unit, quantity: MSG.quantity, grossUnitPrice: MSG.price,
    discountPercent: MSG.discount, vatRateCode: MSG.vatRate, productId: MSG.name,
  };
  return (m && byLineField[m[2]]) || 'Verificați datele facturii.';
}

/** Câmpul din formular pentru o eroare a serverului (pentru erorile care țin de un câmp). */
export function errorField(e: ApiError): string | null {
  if (e.code === 'VALIDATION') return e.detail?.field === 'clientId' ? 'client' : e.detail?.field ?? null;
  if (e.code === 'ISSUE_DATE_IN_FUTURE' || e.code === 'ISSUE_DATE_BEFORE_LAST') return 'issueDate';
  return null;
}

/** Mesajul pentru o eroare a serverului la emitere sau la previzualizare (PATTERN-005). */
export function errorMessage(e: unknown, form: FormState, today: string, vatLabel: (code: string) => string): string {
  if (!(e instanceof ApiError)) return 'Serverul nu a răspuns. Verificați conexiunea și încercați din nou.';
  switch (e.code) {
    case 'VALIDATION':
      return fieldMessage(e.detail?.field ?? '', form);
    case 'ISSUE_DATE_IN_FUTURE':
      return MSG.issueFuture(today);
    case 'ISSUE_DATE_BEFORE_LAST':
      return MSG.issueBeforeLast;
    case 'VAT_ROUNDING_TOLERANCE':
      return `TVA-ul pe cota ${vatLabel(e.detail?.vatRateCode ?? '')} se abate cu 1.00 sau mai mult de baza × cota. `
        + 'e-Factura acceptă o diferență sub 1.00 (regula BR-CO-17). Împărțiți liniile pe mai multe facturi '
        + 'sau grupați liniile identice într-una singură, cu cantitatea lor totală.';
    case 'TOTAL_NEGATIVE':
      return 'Totalul facturii nu poate fi negativ: reducerile depășesc valoarea celorlalte linii.';
    case 'VAT_EXEMPT_UNSUPPORTED':
      return 'Cota „Scutit” nu se poate emite încă: lipsește motivul scutirii cerut de e-Factura. Alegeți altă cotă.';
    case 'ROUNDING_RULE_UNSUPPORTED':
      return 'Regula de rotunjire din setările firmei nu este încă disponibilă. Se emite doar cu calculul pornind de la prețul cu TVA.';
    case 'COMPANY_NOT_VAT_PAYER':
      return 'Firma este setată ca neplătitoare de TVA; aplicația emite deocamdată doar facturi cu TVA.';
    case 'COMPANY_MISSING':
      return 'Datele firmei nu sunt completate, deci factura nu se poate emite.';
    case 'FORBIDDEN':
      return 'Contul dumneavoastră nu poate emite facturi.';
    case 'EXCHANGE_RATE_MISSING':
      return MSG.rateMissing(form.currency);
    default:
      return 'Factura nu a putut fi emisă. Încercați din nou.';
  }
}
