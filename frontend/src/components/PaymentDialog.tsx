import { useEffect, useRef, useState, type FormEvent } from 'react';
import { registerPayment, type PaymentMethod } from '../api';
import { decimal, money } from '../format';
import { ErrorIcon } from '../icons';
import { paymentError, validatePayment, type PaymentContext } from '../paymentForm';

// Dialogul „Înregistrează încasare” din DS-p21-payments (stările „Dialog: …”): suma pornește cu
// restul de plată (D-058), data e azi; la numerar se emite chitanța (D-033), la transfer nu.

type Props = {
  open: boolean; invoiceId: number; number: string; total: number; ctx: PaymentContext;
  onClose: () => void; onSaved: (r: { amount: number; method: PaymentMethod; receiptNumber: string | null }) => void;
};

export default function PaymentDialog({ open, invoiceId, number, total, ctx, onClose, onSaved }: Props) {
  const ref = useRef<HTMLDialogElement>(null);
  const [amount, setAmount] = useState('');
  const [paidOn, setPaidOn] = useState(ctx.today);
  const [method, setMethod] = useState<PaymentMethod>('NUMERAR');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    const d = ref.current;
    if (!d) return;
    if (open && !d.open) {
      setAmount(money(ctx.remaining));
      setPaidOn(ctx.today);
      setMethod('NUMERAR');
      setErrors({});
      d.showModal();
    }
    if (!open && d.open) d.close();
  }, [open, ctx.remaining, ctx.today]);

  async function submit(e: FormEvent) {
    e.preventDefault();
    const v = validatePayment({ amount, paidOn, method }, ctx);
    setErrors(v);
    if (Object.keys(v).length) {
      ref.current?.querySelector<HTMLElement>(v.amount ? '#pay-amount' : '#pay-date')?.focus();
      return;
    }
    setBusy(true);
    try {
      const a = decimal(amount)!;
      const created = await registerPayment(invoiceId, { amount: a, paidOn, method });
      onSaved({ amount: Number(a), method, receiptNumber: created.receiptNumber });
    } catch (err) {
      setErrors(paymentError(err, ctx));
    } finally {
      setBusy(false);
    }
  }

  const err = (k: string) => errors[k] && <div className="err" id={`pay-${k}-err`}><ErrorIcon size={16} /><span>{errors[k]}</span></div>;

  return (
    <dialog ref={ref} className="dialog" aria-labelledby="pay-h" onClose={onClose}>
      <form onSubmit={submit} noValidate>
        <h2 id="pay-h">Înregistrează încasare · <span className="num">{number}</span></h2>
        <p className="hint">Rest de plată: <strong className="num">{money(ctx.remaining)} Lei</strong> din {money(total)} Lei</p>
        <div className="two">
          <div className="field">
            <label htmlFor="pay-amount">Sumă (Lei)</label>
            <input id="pay-amount" className={`input num${errors.amount ? ' has-error' : ''}`} inputMode="decimal" value={amount} disabled={busy}
              onChange={(e) => setAmount(e.target.value)} aria-invalid={errors.amount ? true : undefined}
              aria-describedby={errors.amount ? 'pay-amount-err' : undefined} />
            {err('amount')}
          </div>
          <div className="field">
            <label htmlFor="pay-date">Data încasării</label>
            <input id="pay-date" type="date" className={`input num${errors.paidOn ? ' has-error' : ''}`} value={paidOn} min={ctx.issueDate} max={ctx.today}
              disabled={busy} onChange={(e) => setPaidOn(e.target.value)} aria-invalid={errors.paidOn ? true : undefined}
              aria-describedby={errors.paidOn ? 'pay-paidOn-err' : undefined} />
            {err('paidOn')}
          </div>
        </div>
        <fieldset className="radios" disabled={busy}>
          <legend>Mod de plată</legend>
          <label><input type="radio" name="pay-method" checked={method === 'NUMERAR'} onChange={() => setMethod('NUMERAR')} /> Numerar</label>
          <label><input type="radio" name="pay-method" checked={method === 'TRANSFER'} onChange={() => setMethod('TRANSFER')} /> Transfer bancar</label>
        </fieldset>
        <p className="hint">{method === 'NUMERAR'
          ? 'Se emite chitanța cu următorul număr din seria de chitanțe. Încasarea și chitanța nu se mai pot modifica.'
          : 'Fără chitanță. Încasarea nu se mai poate modifica.'}</p>
        {errors.failure && <div className="banner danger" role="alert"><ErrorIcon /><p><strong>Încasarea nu s-a salvat.</strong> {errors.failure}</p></div>}
        <div className="row">
          <button type="button" className="btn-secondary" onClick={onClose} disabled={busy}>Renunță</button>
          <button type="submit" className="btn btn-inline" disabled={busy} aria-busy={busy || undefined}>{busy ? 'Se salvează…' : 'Salvează încasarea'}</button>
        </div>
      </form>
    </dialog>
  );
}
