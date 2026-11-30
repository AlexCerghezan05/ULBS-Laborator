// Formatarea pentru ecranele de facturare, ca în machete și pe PDF-ul SmartBill (S1): sume cu
// punct și 2 zecimale (360.00), date zz.ll.aaaa, numere fără zerourile de la coadă.

/** 360 → „360.00”; −1.4 → „-1.40”. */
export function money(n: number): string {
  return (Object.is(n, -0) ? 0 : n).toFixed(2);
}

/** Preț unitar: 297.52 → „297.52”, 297.5207 → „297.5207”, 360 → „360.00”. */
export function price(n: number): string {
  const s = String(n);
  const decimals = s.includes('.') ? s.length - s.indexOf('.') - 1 : 0;
  return decimals >= 2 ? s : n.toFixed(2);
}

/** „2026-11-30” → „30.11.2026”. */
export function date(iso: string): string {
  const [y, m, d] = iso.split('-');
  return `${d}.${m}.${y}`;
}

/**
 * Textul scris într-un câmp numeric, normalizat pentru API: spațiile scoase, virgula devine
 * punct. Întoarce null dacă nu e un număr zecimal (fără exponent, fără mai multe puncte).
 */
export function decimal(text: string): string | null {
  const t = text.replace(/\s/g, '').replace(',', '.');
  return /^-?\d+(\.\d+)?$/.test(t) ? t : null;
}

/** Câte zecimale are un număr scris (fără zerourile de la coadă). */
export function decimalPlaces(normalized: string): number {
  const i = normalized.indexOf('.');
  return i < 0 ? 0 : normalized.slice(i + 1).replace(/0+$/, '').length;
}

/** Data de azi a firmei (Europe/Bucharest), AAAA-LL-ZZ, ca pe server (D-056). */
export function todayIso(now: Date = new Date()): string {
  return new Intl.DateTimeFormat('sv-SE', { timeZone: 'Europe/Bucharest' }).format(now);
}

/** Cursul BNR, cu 4 zecimale ca în XML-ul BNR: 5.34 → „5.3400”. */
export function rate(n: number): string {
  return n.toFixed(4);
}

/** Un moment (ISO, cu fus) în ora României: „30.11.2026, 13:45”. */
export function dateTime(iso: string): string {
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Europe/Bucharest', day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
  }).formatToParts(new Date(iso));
  const p = (t: string) => parts.find((x) => x.type === t)?.value ?? '';
  return `${p('day')}.${p('month')}.${p('year')}, ${p('hour')}:${p('minute')}`;
}

/** Moneda ca pe factură: RON → „Lei”, altfel codul (EUR, USD). */
export function currencyLabel(currency: string): string {
  return currency === 'RON' ? 'Lei' : currency;
}
