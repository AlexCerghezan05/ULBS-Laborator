// Dialogul „Înregistrează încasare” (DS-p21-payments): suma cel mult restul de plată (D-058), data
// nu în viitor și nu înaintea emiterii; numerar sau transfer (D-028). Serverul verifică din nou tot.
import { ApiError, type PaymentMethod } from './api';
import { date, decimal, decimalPlaces, money } from './format';

export type PaymentDraft = { amount: string; paidOn: string; method: PaymentMethod };
export type PaymentContext = { remaining: number; issueDate: string; today: string };

export const PAY_MSG = {
  amount: 'Introduceți o sumă pozitivă, cu cel mult 2 zecimale.',
  over: (rest: string) => `Cel mult ${rest} Lei (restul de plată).`,
  paidOn: 'Alegeți data încasării.',
  future: (today: string) => `Data încasării nu poate fi după azi (${date(today)}).`,
  beforeIssue: (issue: string) => `Data încasării nu poate fi înaintea emiterii facturii (${date(issue)}).`,
  noReceiptSeries: 'Nu există o serie de chitanțe. Cereți Admin-ului să adauge una sau alegeți transfer bancar.',
  notPayable: 'Pe un storno nu se înregistrează încasări.',
  server: 'Serverul nu a răspuns. Nimic nu s-a salvat; încercați din nou.',
};

export function validatePayment(d: PaymentDraft, ctx: PaymentContext): Record<string, string> {
  const errors: Record<string, string> = {};
  const a = decimal(d.amount);
  if (a === null || Number(a) <= 0 || decimalPlaces(a) > 2) errors.amount = PAY_MSG.amount;
  else if (Number(a) > ctx.remaining + 1e-9) errors.amount = PAY_MSG.over(money(ctx.remaining));
  if (!d.paidOn) errors.paidOn = PAY_MSG.paidOn;
  else if (d.paidOn > ctx.today) errors.paidOn = PAY_MSG.future(ctx.today);
  else if (d.paidOn < ctx.issueDate) errors.paidOn = PAY_MSG.beforeIssue(ctx.issueDate);
  return errors;
}

/** O eroare a serverului: pe câmp ({amount}, {paidOn}) sau un mesaj general ({failure}). */
export function paymentError(e: unknown, ctx: PaymentContext): Record<string, string> {
  if (e instanceof ApiError) {
    if (e.code === 'PAYMENT_EXCEEDS_BALANCE') return { amount: PAY_MSG.over(money(ctx.remaining)) };
    if (e.code === 'VALIDATION' && e.detail?.field === 'amount') return { amount: PAY_MSG.amount };
    if (e.code === 'VALIDATION' && e.detail?.field === 'paidOn') return { paidOn: PAY_MSG.paidOn };
    if (e.code === 'RECEIPT_SERIES_MISSING') return { failure: PAY_MSG.noReceiptSeries };
    if (e.code === 'NOT_PAYABLE') return { failure: PAY_MSG.notPayable };
  }
  return { failure: PAY_MSG.server };
}
