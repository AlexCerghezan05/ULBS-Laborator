import { useEffect, useRef, useState, type FormEvent } from 'react';
import { ApiError, createClient, type Client, type ClientType } from '../api';
import { BUCHAREST, COUNTIES, SECTORS, cityValid } from '../counties';
import { ChevronIcon, ErrorIcon } from '../icons';

// Dialogul „Client nou” din DS-p21-invoice-form (starea „Client nou (dialog)”). Clienți doar din
// România (D-010); persoana fizică are CNP opțional, fără CIF (D-019); email opțional (D-022);
// județul în cod ISO (D-032); în București, localitatea e sectorul (D-060). Serverul verifică din nou
// tot (POST /api/clients, C-002).

const TYPES: [ClientType, string][] = [['PJ', 'Persoană juridică'], ['PFA', 'PFA'], ['PF', 'Persoană fizică']];

const MSG: Record<string, string> = {
  name: 'Scrieți denumirea clientului.',
  cif: 'Introduceți CIF-ul: 2–10 cifre, cu sau fără RO.',
  regCom: 'Reg. com. are cel mult 32 de caractere.',
  cnp: 'CNP-ul are 13 cifre. Lăsați câmpul gol dacă nu îl aveți.',
  address: 'Scrieți adresa.',
  city: 'Scrieți orașul.',
  sector: 'Alegeți sectorul: în București, e-Factura cere sectorul ca localitate.',
  countyCode: 'Alegeți județul.',
  email: 'Introduceți un email valid sau lăsați câmpul gol.',
};

type Props = { open: boolean; onClose: () => void; onCreated: (c: Client) => void };

export default function NewClientDialog({ open, onClose, onCreated }: Props) {
  const ref = useRef<HTMLDialogElement>(null);
  const [type, setType] = useState<ClientType>('PJ');
  const [v, setV] = useState({ name: '', cif: '', regCom: '', cnp: '', address: '', city: '', countyCode: '', email: '' });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [failure, setFailure] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    const d = ref.current;
    if (!d) return;
    if (open && !d.open) d.showModal();
    if (!open && d.open) d.close();
  }, [open]);

  const company = type !== 'PF';

  function check(): Record<string, string> {
    const e: Record<string, string> = {};
    if (!v.name.trim()) e.name = MSG.name;
    if (company && !/^(RO)?[0-9]{2,10}$/.test(v.cif.replace(/\s/g, '').toUpperCase())) e.cif = MSG.cif;
    if (!company && v.cnp.trim() && !/^[0-9]{13}$/.test(v.cnp.trim())) e.cnp = MSG.cnp;
    if (!v.address.trim()) e.address = MSG.address;
    if (!cityValid(v.countyCode, v.city)) e.city = v.countyCode === BUCHAREST ? MSG.sector : MSG.city;
    if (!v.countyCode) e.countyCode = MSG.countyCode;
    if (v.email.trim() && !/^[^@\s]+@[^@\s]+$/.test(v.email.trim())) e.email = MSG.email;
    return e;
  }

  async function submit(ev: FormEvent) {
    ev.preventDefault();
    const e = check();
    setErrors(e);
    setFailure(null);
    if (Object.keys(e).length) {
      ref.current?.querySelector<HTMLElement>(`#nc-${Object.keys(e)[0]}`)?.focus();
      return;
    }
    setBusy(true);
    try {
      const created = await createClient({
        clientType: type, name: v.name, address: v.address, city: v.city, countyCode: v.countyCode,
        email: v.email || undefined,
        ...(company ? { cif: v.cif, regCom: v.regCom || undefined } : { cnp: v.cnp || undefined }),
      });
      onCreated(created);
      setV({ name: '', cif: '', regCom: '', cnp: '', address: '', city: '', countyCode: '', email: '' });
      setErrors({});
    } catch (err) {
      const field = err instanceof ApiError && err.code === 'VALIDATION' ? err.detail?.field : undefined;
      if (field === 'city' && v.countyCode === BUCHAREST) setErrors({ city: MSG.sector });
      else if (field && MSG[field]) setErrors({ [field]: MSG[field] });
      else setFailure(err instanceof ApiError && err.status === 403
        ? 'Contul dumneavoastră nu poate adăuga clienți.'
        : 'Clientul nu a fost salvat: serverul nu a răspuns. Încercați din nou.');
    } finally {
      setBusy(false);
    }
  }

  function field(key: keyof typeof v, label: string, opts: { optional?: boolean; type?: string; hint?: string; num?: boolean } = {}) {
    const err = errors[key];
    return (
      <div className="field">
        <label htmlFor={`nc-${key}`}>{label}{opts.optional && <span className="muted"> (opțional)</span>}</label>
        <input id={`nc-${key}`} type={opts.type ?? 'text'} className={`input${opts.num ? ' num' : ''}${err ? ' has-error' : ''}`}
          value={v[key]} onChange={(e) => setV({ ...v, [key]: e.target.value })}
          aria-invalid={err ? true : undefined} aria-describedby={err ? `nc-${key}-err` : opts.hint ? `nc-${key}-hint` : undefined} />
        {err ? <div className="err" id={`nc-${key}-err`}><ErrorIcon size={16} /><span>{err}</span></div>
          : opts.hint && <div className="hint" id={`nc-${key}-hint`}>{opts.hint}</div>}
      </div>
    );
  }

  return (
    <dialog ref={ref} className="dialog" aria-labelledby="nc-h" onClose={onClose}>
      <form onSubmit={submit} noValidate>
        <h2 id="nc-h">Client nou</h2>
        {failure && <div className="banner danger" role="alert"><ErrorIcon /><p>{failure}</p></div>}
        <fieldset className="radios">
          <legend>Tip client</legend>
          {TYPES.map(([t, label]) => (
            <label key={t}><input type="radio" name="nc-type" checked={type === t} onChange={() => setType(t)} /> {label}</label>
          ))}
        </fieldset>
        {field('name', 'Denumire')}
        {company ? (
          <div className="two">
            {field('cif', 'CIF', { hint: 'Cu sau fără RO.', num: true })}
            {field('regCom', 'Reg. com.', { optional: true, num: true })}
          </div>
        ) : field('cnp', 'CNP', { optional: true, num: true, hint: 'Fără CNP, e-Factura primește 13 zerouri.' })}
        {field('address', 'Adresă')}
        <div className="two">
          {v.countyCode === BUCHAREST ? (
            <div className="field">
              <label htmlFor="nc-city">Sector</label>
              <div className="sel-wrap">
                <select id="nc-city" className={`input${errors.city ? ' has-error' : ''}`} value={SECTORS.includes(v.city) ? v.city : ''}
                  onChange={(e) => setV({ ...v, city: e.target.value })}
                  aria-invalid={errors.city ? true : undefined} aria-describedby={errors.city ? 'nc-city-err' : undefined}>
                  <option value="">Alegeți…</option>
                  {SECTORS.map((s) => <option key={s} value={s}>{s}</option>)}
                </select>
                <ChevronIcon />
              </div>
              {errors.city && <div className="err" id="nc-city-err"><ErrorIcon size={16} /><span>{errors.city}</span></div>}
            </div>
          ) : field('city', 'Oraș')}
          <div className="field">
            <label htmlFor="nc-countyCode">Județ</label>
            <div className="sel-wrap">
              <select id="nc-countyCode" className={`input${errors.countyCode ? ' has-error' : ''}`} value={v.countyCode}
                onChange={(e) => setV({ ...v, countyCode: e.target.value })}
                aria-invalid={errors.countyCode ? true : undefined} aria-describedby={errors.countyCode ? 'nc-countyCode-err' : undefined}>
                <option value="">Alegeți…</option>
                {COUNTIES.map(([code, name]) => <option key={code} value={code}>{name}</option>)}
              </select>
              <ChevronIcon />
            </div>
            {errors.countyCode && <div className="err" id="nc-countyCode-err"><ErrorIcon size={16} /><span>{errors.countyCode}</span></div>}
          </div>
        </div>
        {field('email', 'Email', { optional: true, type: 'email' })}
        <div className="row">
          <button type="button" className="btn-quiet" onClick={onClose} disabled={busy}>Anulează</button>
          <button type="submit" className="btn btn-inline" disabled={busy} aria-busy={busy || undefined}>
            {busy ? 'Se salvează…' : 'Salvează clientul'}
          </button>
        </div>
      </form>
    </dialog>
  );
}
