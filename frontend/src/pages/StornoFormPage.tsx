import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { ApiError, getStornoForm, issueStorno, type StornoForm } from '../api';
import { date, money } from '../format';
import { ErrorIcon } from '../icons';
import { STORNO_MSG, initialQuantities, stornoTotals, toStornoRequest, validateStorno, type Quantities } from '../stornoForm';

// DS-p21-storno-form (mocks/DS-p21-storno-form.html): storno total sau parțial (D-059). Implicit
// toată cantitatea rămasă; storno-ul ia numărul următor din seria facturii la emitere (D-048).

type Load = { kind: 'loading' } | { kind: 'error' } | { kind: 'notAllowed' } | { kind: 'notFound' } | { kind: 'ready'; form: StornoForm };

function serverMessage(e: unknown): { field?: string; text: string } {
  if (e instanceof ApiError) {
    if (e.code === 'STORNO_EXCEEDS_REMAINING') {
      const m = e.detail?.field ? /^lines\[(\d+)\]/.exec(e.detail.field) : null;
      return m ? { field: m[1], text: STORNO_MSG.exceeds } : { text: STORNO_MSG.exceeds };
    }
    if (e.code === 'STORNO_TOTAL_POSITIVE') return { text: STORNO_MSG.positive };
    if (e.code === 'ISSUE_DATE_IN_FUTURE') return { field: 'issueDate', text: STORNO_MSG.future };
    if (e.code === 'ISSUE_DATE_BEFORE_LAST') return { field: 'issueDate', text: STORNO_MSG.beforeLast };
    if (e.code === 'STORNO_NOT_ALLOWED') return { text: STORNO_MSG.notAllowed };
  }
  return { text: STORNO_MSG.server };
}

export default function StornoFormPage() {
  const { id = '' } = useParams();
  const navigate = useNavigate();
  const [load, setLoad] = useState<Load>({ kind: 'loading' });
  const [q, setQ] = useState<Quantities>({});
  const [issueDate, setIssueDate] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [failure, setFailure] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const fetchForm = useCallback(() => {
    setLoad({ kind: 'loading' });
    getStornoForm(id)
      .then((form) => {
        setLoad({ kind: 'ready', form });
        setQ(initialQuantities(form.lines));
        setIssueDate(form.today);
      })
      .catch((e) => setLoad(e instanceof ApiError && e.code === 'STORNO_NOT_ALLOWED' ? { kind: 'notAllowed' }
        : e instanceof ApiError && (e.status === 404 || e.status === 400) ? { kind: 'notFound' } : { kind: 'error' }));
  }, [id]);

  useEffect(fetchForm, [fetchForm]);

  const back = <Link className="back" to={`/facturi/${id}`}>← Factura{load.kind === 'ready' ? ` ${load.form.number}` : ''}</Link>;

  if (load.kind === 'loading') {
    return (
      <div className="page" aria-busy="true">
        <span className="sr-only" role="status">Se încarcă factura…</span>
        <div className="sk-stack tight" aria-hidden="true"><span className="sk title" /><span className="sk row" /><span className="sk block" /></div>
      </div>
    );
  }
  if (load.kind !== 'ready') {
    const text = load.kind === 'notAllowed' ? STORNO_MSG.notAllowed
      : load.kind === 'notFound' ? 'Factura nu există.' : 'Factura nu s-a încărcat. Serverul nu a răspuns.';
    return (
      <div className="page">
        <div className="head">{back}</div>
        <div className="banner danger" role="alert">
          <ErrorIcon />
          <div>
            <p><strong>{text}</strong></p>
            {load.kind === 'error' && <div className="actions"><button type="button" className="btn-secondary" onClick={fetchForm}>Încearcă din nou</button></div>}
          </div>
        </div>
      </div>
    );
  }

  const form = load.form;
  const totals = stornoTotals(form.lines, q);
  const fieldErrors = { ...validateStorno(form.lines, q), ...errors };
  const positive = totals.total > 0;

  async function submit(e: FormEvent) {
    e.preventDefault();
    const v = validateStorno(form.lines, q);
    if (!issueDate) v.issueDate = STORNO_MSG.issueDate;
    setErrors(v);
    setFailure(null);
    if (Object.keys(v).length || positive) return;
    setBusy(true);
    try {
      const created = await issueStorno(id, toStornoRequest(issueDate, form.lines, q));
      navigate(`/facturi/${created.id}`);
    } catch (err) {
      const m = serverMessage(err);
      if (m.field === 'issueDate') setErrors({ issueDate: m.text });
      else if (m.field !== undefined) setErrors({ [form.lines[Number(m.field)]?.lineId ?? 'lines']: m.text });
      else setFailure(m.text);
      setBusy(false);
    }
  }

  const setAll = (all: boolean) => setQ(all ? initialQuantities(form.lines) : Object.fromEntries(form.lines.map((l) => [l.lineId, '0'])));
  const dateErr = errors.issueDate;

  return (
    <form className="page" onSubmit={submit} noValidate>
      <div className="head">
        {back}
        <div className="titlerow"><h1>Storno la factura <span className="num">{form.number}</span></h1></div>
        <p className="muted sm client-line">{form.clientName}</p>
      </div>
      {form.stornos.length > 0 && (
        <p className="sm">Storno-uri anterioare:{' '}
          {form.stornos.map((s, i) => (
            <span key={s.id}>{i > 0 && ', '}<Link className="num" to={`/facturi/${s.id}`}>{s.number} · {date(s.issueDate)} · {money(s.total)} Lei</Link></span>
          ))}
        </p>
      )}
      <div className="form-row">
        <div className="field">
          <span className="flabel">Serie</span>
          <div className="static">{form.seriesName} · numărul se alocă la emitere</div>
        </div>
        <div className="field">
          <label htmlFor="st-date">Data emiterii</label>
          <input id="st-date" type="date" className={`input num${dateErr ? ' has-error' : ''}`} value={issueDate} max={form.today}
            disabled={busy} onChange={(e) => setIssueDate(e.target.value)}
            aria-invalid={dateErr ? true : undefined} aria-describedby={dateErr ? 'st-date-err' : undefined} />
          {dateErr && <div className="err" id="st-date-err"><ErrorIcon size={16} /><span>{dateErr}</span></div>}
        </div>
      </div>
      <section aria-labelledby="h-l">
        <div className="titlerow">
          <h2 id="h-l" className="section-h">Linii de stornat</h2><span className="spacer" />
          <button type="button" className="btn-quiet" disabled={busy} onClick={() => setAll(true)}>Tot ce a rămas</button>
          <button type="button" className="btn-quiet" disabled={busy} onClick={() => setAll(false)}>Nimic</button>
        </div>
        <table className="view">
          <thead>
            <tr>
              <th scope="col">Produs / serviciu</th><th scope="col" className="r">Facturat</th><th scope="col" className="r">Stornat</th>
              <th scope="col" className="r">Rămas</th><th scope="col" className="r">De stornat</th><th scope="col" className="r">Valoare storno (Lei)</th>
            </tr>
          </thead>
          <tbody>
            {form.lines.map((l) => {
              const err = fieldErrors[l.lineId];
              return (
                <tr key={l.lineId}>
                  <td className="nm">{l.name}<div className="hint">{l.unit} · preț cu TVA <span className="num">{money(l.grossUnitPrice)}</span>
                    {l.discountPercent !== 0 && ` · discount ${l.discountPercent}%`}</div></td>
                  <td className="r num" data-label="Facturat">{l.quantity}</td>
                  <td className="r num" data-label="Stornat">{Math.abs(l.stornoed)}</td>
                  <td className="r num" data-label="Rămas">{l.remaining}</td>
                  <td className="qin" data-label="De stornat">
                    <label className="sr-only" htmlFor={`st-q-${l.lineId}`}>De stornat, {l.name}</label>
                    <input id={`st-q-${l.lineId}`} className={`input num${err ? ' has-error' : ''}`} inputMode="decimal" value={q[l.lineId] ?? ''}
                      disabled={busy || l.remaining === 0} onChange={(e) => { setQ({ ...q, [l.lineId]: e.target.value }); setErrors({}); }}
                      aria-invalid={err ? true : undefined} aria-describedby={err ? `st-q-${l.lineId}-err` : undefined} />
                    {err && <div className="err" id={`st-q-${l.lineId}-err`}><ErrorIcon size={16} /><span>{err}</span></div>}
                  </td>
                  <td className="r num" data-label="Valoare storno">{money(totals.lines[l.lineId] ?? 0)}</td>
                </tr>
              );
            })}
          </tbody>
        </table>
        {fieldErrors.lines && <div className="err"><ErrorIcon size={16} /><span>{fieldErrors.lines}</span></div>}
      </section>
      <div className="totals">
        <div className="row"><span>Valoare fără TVA</span><span className="num">{money(totals.net)}</span></div>
        <div className="row"><span>TVA</span><span className="num">{money(totals.vat)}</span></div>
        <div className="row grand"><span className="lbl">Total storno</span><span className="val num">{money(totals.total)} <span className="cur">Lei</span></span></div>
      </div>
      {positive && (
        <div className="banner danger" role="alert"><ErrorIcon /><div><p><strong>Storno-ul nu poate avea total pozitiv.</strong> Adăugați și linii facturate sau stornați factura în întregime.</p></div></div>
      )}
      {failure && (
        <div className="banner danger" role="alert"><ErrorIcon /><div><p><strong>Storno-ul nu s-a emis.</strong> {failure}</p></div></div>
      )}
      <div className="actions form-actions">
        <button type="submit" className="btn btn-inline" disabled={busy || positive || Object.keys(fieldErrors).length > 0}
          aria-busy={busy || undefined}>{busy ? 'Se emite…' : 'Emite storno'}</button>
        <Link className="btn-secondary" to={`/facturi/${id}`}>Renunță</Link>
      </div>
    </form>
  );
}
