import { useEffect, useRef, useState, type FormEvent } from 'react';
import { ApiError, createProduct, updateProduct, type ListedProduct, type Product, type VatRate } from '../api';
import { PRODUCT_MSG, checkProduct, type ProductField, type ProductForm } from '../clients';
import { decimal, price } from '../format';
import { ChevronIcon, ErrorIcon, InfoIcon } from '../icons';

// Dialogurile „Produs nou” și „Editați produsul” din DS-p21-products: denumire, U.M., prețul cu TVA
// (D-055, cel mult 4 zecimale, D-031), cota (D-020) și, la editare, „Activ”. Fără ștergere: debifat,
// produsul nu mai apare la căutarea din factură (D-071). Aceeași denumire dă 409 PRODUCT_DUPLICATE (D-070).

type Props = {
  open: boolean;
  onClose: () => void;
  onSaved: (p: Product, created: boolean) => void;
  vatRates: VatRate[];
  /** Produsul de editat; lipsă = produs nou. */
  product?: ListedProduct | null;
};

const empty = (vatRates: VatRate[]): ProductForm => ({ name: '', unit: 'buc', price: '', vatRateCode: vatRates[0]?.code ?? '' });

export default function ProductDialog({ open, onClose, onSaved, vatRates, product }: Props) {
  const ref = useRef<HTMLDialogElement>(null);
  const [v, setV] = useState<ProductForm>(empty(vatRates));
  const [active, setActive] = useState(true);
  const [errors, setErrors] = useState<Partial<Record<ProductField, string>>>({});
  const [failure, setFailure] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const editing = Boolean(product);

  useEffect(() => {
    const d = ref.current;
    if (!d) return;
    if (open && !d.open) {
      setV(product
        ? { name: product.name, unit: product.unit, price: price(product.grossUnitPrice), vatRateCode: product.vatRateCode }
        : empty(vatRates));
      setActive(product?.active ?? true);
      setErrors({});
      setFailure(null);
      d.showModal();
    }
    if (!open && d.open) d.close();
  }, [open, product, vatRates]);

  async function submit(ev: FormEvent) {
    ev.preventDefault();
    const e = checkProduct(v);
    setErrors(e);
    setFailure(null);
    if (Object.keys(e).length) {
      ref.current?.querySelector<HTMLElement>(`#pd-${Object.keys(e)[0]}`)?.focus();
      return;
    }
    setBusy(true);
    const body = { name: v.name, unit: v.unit, grossUnitPrice: decimal(v.price) ?? v.price, vatRateCode: v.vatRateCode };
    try {
      const saved = product ? await updateProduct(product.id, { ...body, active }) : await createProduct(body);
      onSaved(saved, !product);
    } catch (err) {
      const code = err instanceof ApiError ? err.code : null;
      const field = code === 'VALIDATION' ? (err as ApiError).detail?.field : undefined;
      const map: Record<string, ProductField> = { name: 'name', unit: 'unit', grossUnitPrice: 'price', vatRateCode: 'vatRateCode' };
      if (code === 'PRODUCT_DUPLICATE') {
        setErrors({ name: PRODUCT_MSG.duplicate });
        ref.current?.querySelector<HTMLElement>('#pd-name')?.focus();
      } else if (field && map[field]) setErrors({ [map[field]]: PRODUCT_MSG[map[field]] });
      else if (code === 'NOT_FOUND') setFailure('Produsul nu mai există. Închideți dialogul și reîncărcați pagina.');
      else setFailure(err instanceof ApiError && err.status === 403
        ? `Contul dumneavoastră nu poate ${editing ? 'modifica' : 'adăuga'} produse.`
        : 'Produsul nu a fost salvat: serverul nu a răspuns. Încercați din nou.');
    } finally {
      setBusy(false);
    }
  }

  function field(key: Exclude<ProductField, 'vatRateCode'>, label: string, opts: { hint?: string; num?: boolean } = {}) {
    const err = errors[key];
    return (
      <div className="field">
        <label htmlFor={`pd-${key}`}>{label}</label>
        <input id={`pd-${key}`} className={`input${opts.num ? ' num' : ''}${err ? ' has-error' : ''}`} inputMode={opts.num ? 'decimal' : undefined}
          value={v[key]} onChange={(e) => setV({ ...v, [key]: e.target.value })}
          aria-invalid={err ? true : undefined} aria-describedby={err ? `pd-${key}-err` : opts.hint ? `pd-${key}-hint` : undefined} />
        {err ? <div className="err" id={`pd-${key}-err`}><ErrorIcon size={16} /><span>{err}</span></div>
          : opts.hint && <div className="hint" id={`pd-${key}-hint`}>{opts.hint}</div>}
      </div>
    );
  }

  return (
    <dialog ref={ref} className="dialog" aria-labelledby="pd-h" onClose={onClose}>
      <form onSubmit={submit} noValidate>
        <h2 id="pd-h">{editing ? 'Editați produsul' : 'Produs nou'}</h2>
        {editing && (
          <div className="banner info" role="note">
            <InfoIcon />
            <p><strong>Facturile emise nu se schimbă.</strong> Ele păstrează denumirea, prețul și cota de la emitere. Modificările se folosesc doar la liniile noi.</p>
          </div>
        )}
        {failure && <div className="banner danger" role="alert"><ErrorIcon /><p>{failure}</p></div>}
        {field('name', 'Denumire')}
        <div className="two">
          {field('unit', 'U.M.', { hint: 'De ex. buc, km, ore.' })}
          {field('price', 'Preț unitar cu TVA (RON)', { num: true })}
        </div>
        <div className="field">
          <label htmlFor="pd-vatRateCode">Cotă TVA</label>
          <div className="sel-wrap">
            <select id="pd-vatRateCode" className={`input${errors.vatRateCode ? ' has-error' : ''}`} value={v.vatRateCode}
              onChange={(e) => setV({ ...v, vatRateCode: e.target.value })}
              aria-invalid={errors.vatRateCode ? true : undefined} aria-describedby={errors.vatRateCode ? 'pd-vatRateCode-err' : undefined}>
              {!v.vatRateCode && <option value="">Alegeți…</option>}
              {vatRates.map((r) => <option key={r.code} value={r.code}>{r.label}</option>)}
            </select>
            <ChevronIcon />
          </div>
          {errors.vatRateCode && <div className="err" id="pd-vatRateCode-err"><ErrorIcon size={16} /><span>{errors.vatRateCode}</span></div>}
        </div>
        {editing && (
          <div className="field">
            <label className="check"><input type="checkbox" checked={active} onChange={(e) => setActive(e.target.checked)} aria-describedby="pd-active-hint" /> Activ (apare la căutarea din factură)</label>
            <div className="hint" id="pd-active-hint">
              {active ? 'Debifați ca produsul să nu mai apară la căutarea din factură. Nu se șterge.'
                : 'Un produs inactiv nu mai apare la căutarea din formularul de factură. Facturile emise rămân neschimbate; îl puteți reactiva oricând.'}
            </div>
          </div>
        )}
        <div className="row">
          <button type="button" className="btn-quiet" onClick={onClose} disabled={busy}>Anulează</button>
          <button type="submit" className="btn btn-inline" disabled={busy} aria-busy={busy || undefined}>
            {busy ? 'Se salvează…' : editing ? 'Salvați modificările' : 'Adăugați produsul'}
          </button>
        </div>
      </form>
    </dialog>
  );
}
