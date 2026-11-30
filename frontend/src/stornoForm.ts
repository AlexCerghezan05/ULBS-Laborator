// Formularul de storno (DS-p21-storno-form, D-059): pe fiecare linie, cantitatea de stornat,
// pozitivă, cel mult cât a rămas. Valorile afișate urmează regula GROSS a serverului (D-052);
// o linie stornată pe tot restul ia exact restul (remainingNet/Vat). Serverul recalculează tot.
import type { StornoFormLine, StornoRequest } from './api';
import { decimal, decimalPlaces } from './format';

/** Cantitățile scrise, după lineId. */
export type Quantities = Record<number, string>;

export const STORNO_MSG = {
  quantity: 'Introduceți o cantitate pozitivă sau 0, cu cel mult 4 zecimale.',
  over: (rest: string) => `Cel mult ${rest} (rămas nestornat).`,
  empty: 'Alegeți cel puțin o linie cu o cantitate de stornat.',
  issueDate: 'Alegeți data emiterii.',
  future: 'Data emiterii nu poate fi după azi.',
  beforeLast: 'Data emiterii este înaintea ultimei facturi din serie. Alegeți o dată ulterioară.',
  positive: 'Storno-ul nu poate avea total pozitiv. Adăugați și linii facturate sau stornați factura în întregime.',
  exceeds: 'Storno-ul depășește ce a rămas nestornat din factură. Reîncărcați pagina: poate a fost emis între timp alt storno.',
  notAllowed: 'Această factură nu se poate storna.',
  server: 'Serverul nu a răspuns. Nimic nu s-a salvat; încercați din nou.',
};

const abs = (n: number) => Math.abs(n);
const rest = (l: StornoFormLine) => String(abs(l.remaining));

export function initialQuantities(lines: StornoFormLine[]): Quantities {
  return Object.fromEntries(lines.map((l) => [l.lineId, rest(l)]));
}

/** Erorile după lineId; „lines” când nu e nimic de stornat. */
export function validateStorno(lines: StornoFormLine[], q: Quantities): Record<string, string> {
  const errors: Record<string, string> = {};
  let any = false;
  for (const l of lines) {
    const t = decimal(q[l.lineId] ?? '0');
    if (t === null || Number(t) < 0 || decimalPlaces(t) > 4) errors[l.lineId] = STORNO_MSG.quantity;
    else if (Number(t) > abs(l.remaining)) errors[l.lineId] = STORNO_MSG.over(rest(l));
    else if (Number(t) > 0) any = true;
  }
  if (!any && Object.keys(errors).length === 0) errors.lines = STORNO_MSG.empty;
  return errors;
}

/** Rotunjire la 2 zecimale, half-up departe de zero, ca pe server. */
function round2(n: number): number {
  const r = Math.round(abs(n) * 100 + 1e-9) / 100;
  return n < 0 ? -r : r;
}

/** Valoarea cu TVA a fiecărei linii și totalurile storno-ului (negative). */
export function stornoTotals(lines: StornoFormLine[], q: Quantities) {
  const values: Record<number, number> = {};
  let net = 0;
  let vat = 0;
  for (const l of lines) {
    const t = decimal(q[l.lineId] ?? '0');
    const n = t === null ? 0 : Math.min(Number(t), abs(l.remaining));
    if (n <= 0) {
      values[l.lineId] = 0;
      continue;
    }
    let lineNet: number;
    let lineVat: number;
    if (n === abs(l.remaining)) {
      lineNet = -l.remainingNet;
      lineVat = -l.remainingVat;
    } else {
      const qty = -Math.sign(l.quantity) * n;
      const gross = round2(qty * l.grossUnitPrice * (1 - l.discountPercent / 100));
      lineNet = round2(gross / (1 + l.vatPercent / 100));
      lineVat = round2(gross - lineNet);
    }
    values[l.lineId] = round2(lineNet + lineVat);
    net = round2(net + lineNet);
    vat = round2(vat + lineVat);
  }
  return { lines: values, net, vat, total: round2(net + vat) };
}

export function toStornoRequest(issueDate: string, lines: StornoFormLine[], q: Quantities): StornoRequest {
  return {
    issueDate,
    lines: lines
      .map((l) => ({ lineId: l.lineId, quantity: decimal(q[l.lineId] ?? '0') ?? '0' }))
      .filter((l) => Number(l.quantity) > 0),
  };
}
