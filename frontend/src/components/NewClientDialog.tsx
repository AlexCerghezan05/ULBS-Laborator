import { useEffect, useRef, useState, type FormEvent } from 'react';
import { ApiError, createClient, updateClient, type Client, type ClientType } from '../api';
import { CLIENT_MSG, EMPTY_CLIENT, TYPE_LABEL, checkClient, clientFormOf, type ClientField, type ClientForm } from '../clients';
import { BUCHAREST, COUNTIES, SECTORS } from '../counties';
import { ChevronIcon, ErrorIcon, InfoIcon } from '../icons';

// Dialogul „Client nou” din DS-p21-invoice-form (starea „Client nou (dialog)”) și dialogurile „Client nou”
// și „Editați clientul” din DS-p21-clients. Clienți doar din România (D-010); persoana fizică are CNP
// opțional, fără CIF (D-019); email opțional (D-022); județul în cod ISO (D-032); în București,
// localitatea e sectorul (D-060); CIF-ul și CNP-ul cu cifra de control (D-069). Un CIF sau CNP folosit
// deja dă 409 CLIENT_DUPLICATE (D-070). Serverul verifică din nou tot (C-002).

const TYPES = Object.entries(TYPE_LABEL) as [ClientType, string][];

type Props = {
  open: boolean;
  onClose: () => void;
  onSaved: (c: Client) => void;
  /** Clientul de editat; lipsă = client nou. */
  client?: Client | null;
  /** Deschide clientul existent când CIF-ul/CNP-ul e deja folosit (ecranul Clienți). */
  onOpenExisting?: (id: number) => void;
};

type Duplicate = { id: number; field: 'cif' | 'cnp' };

export default function NewClientDialog({ open, onClose, onSaved, client, onOpenExisting }: Props) {
  const ref = useRef<HTMLDialogElement>(null);
  const [v, setV] = useState<ClientForm>(EMPTY_CLIENT);
  const [errors, setErrors] = useState<Partial<Record<ClientField, string>>>({});
  const [failure, setFailure] = useState<string | null>(null);
  const [duplicate, setDuplicate] = useState<Duplicate | null>(null);
  const [busy, setBusy] = useState(false);
  const editing = Boolean(client);

  useEffect(() => {
    const d = ref.current;
    if (!d) return;
    if (open && !d.open) {
      setV(client ? clientFormOf(client) : EMPTY_CLIENT);
      setErrors({});
      setFailure(null);
      setDuplicate(null);
      d.showModal();
    }
    if (!open && d.open) d.close();
  }, [open, client]);

  const company = v.type !== 'PF';

  async function submit(ev: FormEvent) {
    ev.preventDefault();
    const e = checkClient(v);
    setErrors(e);
    setFailure(null);
    setDuplicate(null);
    if (Object.keys(e).length) {
      ref.current?.querySelector<HTMLElement>(`#nc-${Object.keys(e)[0]}`)?.focus();
      return;
    }
    setBusy(true);
    const body = {
      clientType: v.type, name: v.name, address: v.address, city: v.city, countyCode: v.countyCode,
      email: v.email || undefined,
      ...(company ? { cif: v.cif, regCom: v.regCom || undefined } : { cnp: v.cnp || undefined }),
    };
    try {
      const saved = client ? await updateClient(client.id, body) : await createClient(body);
      onSaved(saved);
      setV(EMPTY_CLIENT);
      setErrors({});
    } catch (err) {
      const code = err instanceof ApiError ? err.code : null;
      const field = code === 'VALIDATION' ? (err as ApiError).detail?.field : undefined;
      if (code === 'CLIENT_DUPLICATE') {
        const f = company ? 'cif' : 'cnp';
        setDuplicate({ id: Number((err as ApiError).detail?.clientId), field: f });
        setErrors({ [f]: company ? 'Acest CIF e folosit deja de alt client.' : 'Acest CNP e folosit deja de alt client.' });
      } else if (field === 'city' && v.countyCode === BUCHAREST) setErrors({ city: CLIENT_MSG.sector });
      else if (field && field in CLIENT_MSG) setErrors({ [field]: CLIENT_MSG[field as ClientField] });
      else if (code === 'NOT_FOUND') setFailure('Clientul nu mai există. Închideți dialogul și reîncărcați pagina.');
      else setFailure(err instanceof ApiError && err.status === 403
        ? `Contul dumneavoastră nu poate ${editing ? 'modifica' : 'adăuga'} clienți.`
        : 'Clientul nu a fost salvat: serverul nu a răspuns. Încercați din nou.');
    } finally {
      setBusy(false);
    }
  }

  function field(key: ClientField, label: string, opts: { optional?: boolean; type?: string; hint?: string; num?: boolean } = {}) {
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
        <h2 id="nc-h">{editing ? 'Editați clientul' : 'Client nou'}</h2>
        {editing && (
          <div className="banner info" role="note">
            <InfoIcon />
            <p><strong>Facturile emise nu se schimbă.</strong> Ele păstrează datele clientului de la emitere. Modificările se folosesc doar la facturile noi.</p>
          </div>
        )}
        {failure && <div className="banner danger" role="alert"><ErrorIcon /><p>{failure}</p></div>}
        {duplicate && (
          <div className="banner danger" role="alert">
            <ErrorIcon />
            <div>
              <p><strong>Există deja un client cu acest {duplicate.field === 'cif' ? 'CIF' : 'CNP'}.</strong>
                {onOpenExisting ? ' Deschideți-l în loc să adăugați unul nou.' : ' Căutați-l după CIF sau CNP în câmpul „Client”.'}</p>
              {onOpenExisting && Number.isFinite(duplicate.id) && (
                <div className="actions">
                  <button type="button" className="btn-secondary" onClick={() => onOpenExisting(duplicate.id)}>Deschideți clientul</button>
                </div>
              )}
            </div>
          </div>
        )}
        <fieldset className="radios">
          <legend>Tip client</legend>
          {TYPES.map(([t, label]) => (
            <label key={t}><input type="radio" name="nc-type" checked={v.type === t} onChange={() => setV({ ...v, type: t })} /> {label}</label>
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
            {busy ? 'Se salvează…' : editing ? 'Salvați modificările' : 'Salvează clientul'}
          </button>
        </div>
      </form>
    </dialog>
  );
}
