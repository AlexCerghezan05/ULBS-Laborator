import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { Link, Navigate } from 'react-router';
import {
  ApiError, getInvoiceForm, issueInvoice, previewInvoice, searchClients, searchProducts,
  type Client, type Currency, type ExchangeRate, type FormData, type Preview, type Product,
} from '../api';
import Combobox from '../components/Combobox';
import NewClientDialog from '../components/NewClientDialog';
import { canWrite, useMe } from '../components/AppShell';
import { countyName } from '../counties';
import { currencyLabel, date, money, rate } from '../format';
import { ChevronIcon, CheckCircleIcon, ErrorIcon, PlusIcon, SearchIcon, TrashIcon, WarnIcon } from '../icons';
import {
  completeLines, emptyLine, errorField, errorMessage, toRequest, validate,
  type Errors, type FormLine, type FormState,
} from '../invoiceForm';

// DS-p21-invoice-form (mocks/DS-p21-invoice-form.html), varianta simplă, într-o coloană. Prețul
// se scrie cu TVA (D-052); totalurile le calculează serverul (previzualizare). Moneda RON, EUR sau
// USD: cursul BNR și echivalentul în RON vin din previzualizare (D-008, D-061, D-062). Doar seriile
// cu contor, fără proformă (butonul în starea D-017).

const CURRENCIES: Currency[] = ['RON', 'EUR', 'USD'];

/** Cursul sub câmpurile documentului, ca în machetă; „curs de rezervă” când lipsește cel așteptat. */
function RateNote({ r }: { r: ExchangeRate }) {
  if (r.fallback) {
    return (
      <div className="rate warn" role="status">
        <WarnIcon />
        <div><strong>Curs de rezervă: 1 {r.currency} = <span className="num">{rate(r.rate)}</span> Lei</strong>{' '}
          <span className="muted">(BNR, <span className="num">{date(r.rateDate)}</span>).
            {r.expectedDate && <> Cursul din ziua bancară precedentă (<span className="num">{date(r.expectedDate)}</span>) lipsește;</>} factura va purta mențiunea.</span></div>
      </div>
    );
  }
  return (
    <div className="rate"><span className="muted">Curs BNR din <span className="num">{date(r.rateDate)}</span>:</span>{' '}
      <strong className="num">1 {r.currency} = {rate(r.rate)} Lei</strong></div>
  );
}

type Load = { kind: 'loading' } | { kind: 'error' } | { kind: 'ready'; data: FormData };

const clientMeta = (c: Client) =>
  [c.cif ? `CIF ${c.cif}` : c.cnp ? `CNP ${c.cnp}` : null, `${c.address}, ${c.city}, Județ: ${countyName(c.countyCode)}`]
    .filter(Boolean).join(' · ');

function FieldError({ id, text }: { id: string; text?: string }) {
  if (!text) return null;
  return <div className="err" id={id}><ErrorIcon size={16} /><span>{text}</span></div>;
}

export default function InvoiceFormPage() {
  const me = useMe();
  const [load, setLoad] = useState<Load>({ kind: 'loading' });

  const fetchForm = useCallback(() => {
    setLoad({ kind: 'loading' });
    getInvoiceForm().then((data) => setLoad({ kind: 'ready', data })).catch(() => setLoad({ kind: 'error' }));
  }, []);
  useEffect(fetchForm, [fetchForm]);

  if (!canWrite(me)) return <Navigate to="/facturi" replace />;

  const head = (
    <div className="head">
      <div className="crumbs"><Link to="/facturi">Facturi</Link> / Factură nouă</div>
      <h1>Factură nouă</h1>
    </div>
  );
  if (load.kind === 'loading') {
    return (
      <div className="page" aria-busy="true">
        <span className="sr-only" role="status">Se încarcă formularul facturii…</span>
        {head}
        <div className="sk-stack tight" aria-hidden="true"><span className="sk row" /><span className="sk row" /><span className="sk block" /></div>
      </div>
    );
  }
  if (load.kind === 'error') {
    return (
      <div className="page">
        {head}
        <div className="banner danger" role="alert">
          <ErrorIcon />
          <div>
            <p><strong>Formularul nu s-a încărcat.</strong> Serverul nu a răspuns. Verificați conexiunea și încercați din nou.</p>
            <div className="actions"><button type="button" className="btn-secondary" onClick={fetchForm}>Încearcă din nou</button></div>
          </div>
        </div>
      </div>
    );
  }
  return <InvoiceForm data={load.data} head={head} />;
}

function initialForm(data: FormData): FormState {
  return {
    seriesId: data.series[0]?.id ?? null,
    issueDate: data.today,
    dueDate: data.today,
    currency: 'RON',
    client: null,
    lines: [emptyLine(data.defaultUnit, data.vatRates[0]?.code ?? '')],
  };
}

function InvoiceForm({ data, head }: { data: FormData; head: ReactNode }) {
  const [form, setForm] = useState<FormState>(() => initialForm(data));
  const [clientText, setClientText] = useState('');
  const [errors, setErrors] = useState<Errors>({});
  // Crește la fiecare emitere refuzată: sumarul erorilor primește focusul.
  const [attempt, setAttempt] = useState(0);
  const [preview, setPreview] = useState<{ keys: number[]; result: Preview } | null>(null);
  const [previewError, setPreviewError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [issued, setIssued] = useState<{ id: number; number: string } | null>(null);
  const [dialog, setDialog] = useState(false);
  const summaryRef = useRef<HTMLDivElement>(null);
  const successRef = useRef<HTMLDivElement>(null);

  const ro = issued !== null;
  const vatLabel = useCallback((code: string) => data.vatRates.find((r) => r.code === code)?.label ?? code, [data.vatRates]);
  const seriesName = data.series.find((s) => s.id === form.seriesId)?.name ?? '';

  // Previzualizarea totalurilor din liniile complete, după o pauză scurtă (D-052, calculul pe server).
  const complete = useMemo(() => completeLines(form), [form]);
  // Moneda și data emiterii aleg cursul, deci schimbă și ele previzualizarea.
  const previewKey = JSON.stringify([toRequest(form, complete).lines, form.currency, form.issueDate]);
  useEffect(() => {
    if (ro) return;
    if (complete.length === 0) { setPreview(null); setPreviewError(null); return; }
    let live = true;
    const keys = complete.map((l) => l.key);
    const t = setTimeout(() => {
      previewInvoice(toRequest(form, complete))
        .then((result) => { if (live) { setPreview({ keys, result }); setPreviewError(null); } })
        .catch((e) => { if (live) setPreviewError(errorMessage(e, form, data.today, vatLabel)); });
    }, 300);
    return () => { live = false; clearTimeout(t); };
  }, [previewKey, ro]);

  useEffect(() => { if (attempt) summaryRef.current?.focus(); }, [attempt]);
  // După o emitere refuzată, o eroare dispare când câmpul ei e corectat, iar sumarul rămâne la zi.
  useEffect(() => {
    setErrors((prev) => {
      if (Object.keys(prev).length === 0) return prev;
      const now = validate(form, data.today);
      const kept = Object.fromEntries(Object.keys(prev).filter((k) => k in now).map((k) => [k, now[k]]));
      return Object.keys(kept).length === Object.keys(prev).length ? prev : kept;
    });
  }, [form, data.today]);
  const errorCount = Object.keys(errors).filter((k) => k !== '_').length;
  const summary = errors._ ? 'Factura nu a fost emisă.'
    : errorCount === 1 ? 'Factura nu a fost emisă. Corectați un câmp:'
      : errorCount > 1 ? `Factura nu a fost emisă. Corectați ${errorCount} câmpuri:` : null;
  useEffect(() => { if (issued) successRef.current?.focus(); }, [issued]);

  function update(patch: Partial<FormState>) {
    setForm((f) => ({ ...f, ...patch }));
  }

  function updateLine(key: number, patch: Partial<FormLine>) {
    setForm((f) => ({ ...f, lines: f.lines.map((l) => (l.key === key ? { ...l, ...patch } : l)) }));
  }

  function pickClient(c: Client) {
    update({ client: c });
    setClientText(c.name);
    setErrors(({ client: _, ...rest }) => rest);
  }

  function pickProduct(key: number, p: Product) {
    updateLine(key, { productId: p.id, name: p.name, unit: p.unit, price: String(p.grossUnitPrice), vatRateCode: p.vatRateCode });
  }

  async function submit(e: FormEvent) {
    e.preventDefault();
    const found = validate(form, data.today);
    setErrors(found);
    if (Object.keys(found).length) {
      setAttempt((n) => n + 1);
      return;
    }
    setBusy(true);
    try {
      setIssued(await issueInvoice(toRequest(form)));
    } catch (err) {
      const message = errorMessage(err, form, data.today, vatLabel);
      const field = err instanceof ApiError ? errorField(err) : null;
      setErrors(field ? { [field]: message } : { _: message });
      setAttempt((n) => n + 1);
    } finally {
      setBusy(false);
    }
  }

  function reset() {
    setForm(initialForm(data));
    setClientText('');
    setErrors({});
    setPreview(null);
    setIssued(null);
  }

  const fieldIds: Record<string, string> = { client: 'f-client', issueDate: 'f-issue', dueDate: 'f-due', seriesId: 'f-serie', currency: 'f-cur', lines: 'add-line' };
  const anchor = (field: string) => {
    if (fieldIds[field]) return fieldIds[field];
    const m = /^lines\[(\d+)\]\.(\w+)$/.exec(field);
    if (!m) return '';
    const line = form.lines[Number(m[1])];
    return line ? `l-${line.key}-${m[2]}` : '';
  };
  const labelOf = (field: string) => {
    const m = /^lines\[(\d+)\]\.(\w+)$/.exec(field);
    if (m) {
      const names: Record<string, string> = { name: 'produs / serviciu', unit: 'U.M.', quantity: 'cantitate', grossUnitPrice: 'preț cu TVA', discountPercent: 'discount', vatRateCode: 'cotă TVA' };
      return `Linia ${Number(m[1]) + 1}, ${names[m[2]] ?? m[2]}`;
    }
    return ({ client: 'Client', issueDate: 'Data emiterii', dueDate: 'Termen de plată', seriesId: 'Serie', currency: 'Monedă', lines: 'Linii' } as Record<string, string>)[field] ?? '';
  };

  function goToField(field: string) {
    const id = anchor(field);
    const m = /^lines\[(\d+)\]\.(unit|discountPercent)$/.exec(field);
    if (m) updateLine(form.lines[Number(m[1])].key, { open: true });
    setTimeout(() => document.getElementById(id)?.focus(), 0);
  }

  const shownTotals = preview?.result;
  const cur = currencyLabel(form.currency);
  // Cursul arătat e cel al ultimei previzualizări, doar dacă e în moneda aleasă acum.
  const shownRate = shownTotals?.exchangeRate?.currency === form.currency ? shownTotals.exchangeRate : null;
  const lineValue = (key: number) => {
    const i = preview?.keys.indexOf(key) ?? -1;
    return i >= 0 ? money(preview!.result.lines[i].grossAmount) : '';
  };

  return (
    <>
    <form className="page" onSubmit={submit} noValidate>
      {issued ? (
        <div className="head">
          <div className="crumbs"><Link to="/facturi">Facturi</Link> / Factura {issued.number}</div>
          <h1>Factura <span className="num">{issued.number}</span></h1>
        </div>
      ) : head}

      {issued && (
        <div className="banner success" role="status" tabIndex={-1} ref={successRef}>
          <CheckCircleIcon />
          <div>
            <h2>Factura {issued.number} a fost emisă</h2>
            <p className="sm">Numărul {issued.number} a fost alocat din seria {seriesName}. Factura emisă nu se mai modifică.</p>
            <div className="row">
              <Link className="btn btn-inline" to={`/facturi/${issued.id}`}>Deschide factura {issued.number}</Link>
              <button type="button" className="btn-quiet" onClick={reset}>Factură nouă</button>
            </div>
          </div>
        </div>
      )}

      {summary && (
        <div className="banner danger" role="alert" tabIndex={-1} ref={summaryRef}>
          <ErrorIcon />
          <div>
            <h2>{summary}</h2>
            {errors._ ? <p className="sm">{errors._}</p> : (
              <ul>
                {Object.entries(errors).map(([field, text]) => (
                  <li key={field}><a href={`#${anchor(field)}`} onClick={(e) => { e.preventDefault(); goToField(field); }}>{labelOf(field)}: {text}</a></li>
                ))}
              </ul>
            )}
          </div>
        </div>
      )}

      <section aria-labelledby="h-doc">
        <h2 id="h-doc" className="section-h">Document</h2>
        <div className="fields">
          <div className="field">
            <label htmlFor="f-serie">Serie</label>
            <div className="sel-wrap">
              <select id="f-serie" className="input" value={form.seriesId ?? ''} disabled={ro}
                onChange={(e) => update({ seriesId: Number(e.target.value) })}>
                {data.series.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
              </select>
              <ChevronIcon />
            </div>
            <FieldError id="e-serie" text={errors.seriesId} />
          </div>
          <div className="field">
            <span className="flabel">Număr</span>
            <div className="static">{issued ? <><strong className="num">{issued.number}</strong><span className="label-tag success">Emisă</span></> : 'Se alocă la emitere'}</div>
          </div>
          <div className="field">
            <label htmlFor="f-issue">Data emiterii</label>
            <input id="f-issue" type="date" className={`input num${errors.issueDate ? ' has-error' : ''}`} value={form.issueDate} max={data.today}
              disabled={ro} onChange={(e) => update({ issueDate: e.target.value })}
              aria-invalid={errors.issueDate ? true : undefined} aria-describedby={errors.issueDate ? 'e-issue' : undefined} />
            <FieldError id="e-issue" text={errors.issueDate} />
          </div>
          <div className="field">
            <label htmlFor="f-due">Termen de plată</label>
            <input id="f-due" type="date" className={`input num${errors.dueDate ? ' has-error' : ''}`} value={form.dueDate} min={form.issueDate}
              disabled={ro} onChange={(e) => update({ dueDate: e.target.value })}
              aria-invalid={errors.dueDate ? true : undefined} aria-describedby={errors.dueDate ? 'e-due' : undefined} />
            <FieldError id="e-due" text={errors.dueDate} />
          </div>
          <div className="field">
            <label htmlFor="f-cur">Monedă</label>
            <div className="sel-wrap">
              <select id="f-cur" className="input" value={form.currency} disabled={ro}
                onChange={(e) => update({ currency: e.target.value as Currency })}>
                {CURRENCIES.map((c) => <option key={c} value={c}>{c}</option>)}
              </select>
              <ChevronIcon />
            </div>
            <FieldError id="e-cur" text={errors.currency} />
          </div>
        </div>
        {form.currency !== 'RON' && shownRate && <RateNote r={shownRate} />}
      </section>

      <section className="client" aria-labelledby="h-cli">
        <h2 id="h-cli" className="section-h">Client</h2>
        <div className="field">
          <label htmlFor="f-client" className="sr-only">Client</label>
          {ro ? <div className="client-name">{form.client?.name}</div> : (
            <Combobox<Client>
              id="f-client" value={clientText} icon={<SearchIcon />} multiline
              placeholder="Căutați după denumire sau CIF" invalid={Boolean(errors.client)}
              describedBy={errors.client ? 'e-client' : form.client ? 'client-meta' : undefined}
              onChange={(t) => { setClientText(t); if (form.client) update({ client: null }); }}
              search={searchClients} onPick={pickClient} itemKey={(c) => c.id}
              render={(c) => <><span className="opt-main">{c.name}</span><span className="opt-sub num">{clientMeta(c)}</span></>}
            />
          )}
          {errors.client ? <FieldError id="e-client" text={errors.client} />
            : form.client && <div className="client-meta sm num" id="client-meta">{clientMeta(form.client)}</div>}
          {!form.client && !errors.client && !ro && (
            <div className="hint">Alegeți un client existent sau <button type="button" className="link" onClick={() => setDialog(true)}>adăugați unul nou</button>.</div>
          )}
        </div>
      </section>

      <section aria-labelledby="h-lines">
        <h2 id="h-lines" className="section-h">Linii</h2>
        {form.lines.length === 0 ? (
          <p className="empty-text">Nicio linie încă. Adăugați produsele sau serviciile facturate.</p>
        ) : (
          <table className="lines">
            <colgroup><col /><col className="c-q" /><col className="c-p" /><col className="c-t" /><col className="c-v" /><col className="c-a" /></colgroup>
            <thead>
              <tr>
                <th scope="col">Produs / serviciu</th><th scope="col" className="r">Cant.</th><th scope="col" className="r">Preț cu TVA ({cur})</th>
                <th scope="col">Cotă TVA</th><th scope="col" className="r">Valoare cu TVA ({cur})</th><th scope="col"><span className="sr-only">Acțiuni</span></th>
              </tr>
            </thead>
            {form.lines.map((l, i) => {
              const n = i + 1;
              const err = (f: string) => errors[`lines[${i}].${f}`];
              const inputProps = (f: string, id: string) => ({
                id, disabled: ro,
                'aria-invalid': err(f) ? true : undefined,
                'aria-describedby': err(f) ? `${id}-err` : undefined,
              });
              const hiddenError = !l.open && (err('unit') || err('discountPercent'));
              return (
                <tbody key={l.key}>
                  <tr className="line">
                    <td className="c-desc" data-label="Produs / serviciu">
                      {ro ? <div className="ro-text">{l.name}</div> : (
                        <Combobox<Product>
                          id={`l-${l.key}-name`} value={l.name} multiline minChars={2} label={`Produs / serviciu, linia ${n}`}
                          invalid={Boolean(err('name'))} describedBy={err('name') ? `l-${l.key}-name-err` : undefined}
                          onChange={(t) => updateLine(l.key, { name: t, productId: null })}
                          search={searchProducts} onPick={(p) => pickProduct(l.key, p)} itemKey={(p) => p.id}
                          render={(p) => <><span className="opt-main">{p.name}</span><span className="opt-sub num">{money(p.grossUnitPrice)} Lei / {p.unit} · {vatLabel(p.vatRateCode)}</span></>}
                        />
                      )}
                      <FieldError id={`l-${l.key}-name-err`} text={err('name')} />
                      {!l.open && l.discount !== '0' && l.discount !== '' && <div className="line-sum hint">Discount {l.discount}%</div>}
                      {hiddenError && <div className="err"><ErrorIcon size={16} /><span>Verificați U.M. și discountul, la „Mai multe”.</span></div>}
                    </td>
                    <td className="r" data-label="Cantitate">
                      <input className={`input num${err('quantity') ? ' has-error' : ''}`} inputMode="decimal" value={l.quantity}
                        aria-label={`Cantitate, linia ${n}`} {...inputProps('quantity', `l-${l.key}-quantity`)}
                        onChange={(e) => updateLine(l.key, { quantity: e.target.value })} />
                      <FieldError id={`l-${l.key}-quantity-err`} text={err('quantity')} />
                    </td>
                    <td className="r" data-label={`Preț cu TVA (${cur})`}>
                      <input className={`input num${err('grossUnitPrice') ? ' has-error' : ''}`} inputMode="decimal" value={l.price}
                        aria-label={`Preț unitar cu TVA, linia ${n}`} {...inputProps('grossUnitPrice', `l-${l.key}-grossUnitPrice`)}
                        onChange={(e) => updateLine(l.key, { price: e.target.value })} />
                      <FieldError id={`l-${l.key}-grossUnitPrice-err`} text={err('grossUnitPrice')} />
                    </td>
                    <td data-label="Cotă TVA">
                      <div className="sel-wrap">
                        <select className="input" value={l.vatRateCode} aria-label={`Cotă TVA, linia ${n}`} {...inputProps('vatRateCode', `l-${l.key}-vatRateCode`)}
                          onChange={(e) => updateLine(l.key, { vatRateCode: e.target.value })}>
                          {data.vatRates.map((r) => <option key={r.code} value={r.code}>{r.label}</option>)}
                        </select>
                        <ChevronIcon />
                      </div>
                    </td>
                    <td className="r ro num" data-label={`Valoare cu TVA (${cur})`}>{lineValue(l.key)}</td>
                    <td className="c-act">
                      {!ro && (
                        <>
                          <button className="more-btn" type="button" aria-expanded={l.open} aria-controls={`more-${l.key}`}
                            onClick={() => updateLine(l.key, { open: !l.open })}>Mai multe <ChevronIcon /></button>
                          <button className="icon-btn" type="button" aria-label={`Șterge linia ${n}`}
                            onClick={() => update({ lines: form.lines.filter((x) => x.key !== l.key) })}><TrashIcon /></button>
                        </>
                      )}
                    </td>
                  </tr>
                  <tr className="more" id={`more-${l.key}`} hidden={!l.open}>
                    <td colSpan={6}>
                      <div className="more-panel">
                        <div className="field">
                          <label htmlFor={`l-${l.key}-unit`}>U.M.</label>
                          <input className={`input${err('unit') ? ' has-error' : ''}`} value={l.unit} {...inputProps('unit', `l-${l.key}-unit`)}
                            onChange={(e) => updateLine(l.key, { unit: e.target.value })} />
                          <FieldError id={`l-${l.key}-unit-err`} text={err('unit')} />
                        </div>
                        <div className="field">
                          <label htmlFor={`l-${l.key}-discountPercent`}>Discount</label>
                          <div className="suffix">
                            <input className={`input num${err('discountPercent') ? ' has-error' : ''}`} inputMode="decimal" value={l.discount}
                              {...inputProps('discountPercent', `l-${l.key}-discountPercent`)}
                              onChange={(e) => updateLine(l.key, { discount: e.target.value })} />
                            <span aria-hidden="true">%</span>
                          </div>
                          <FieldError id={`l-${l.key}-discountPercent-err`} text={err('discountPercent')} />
                        </div>
                      </div>
                    </td>
                  </tr>
                </tbody>
              );
            })}
          </table>
        )}
        {!ro && (
          <div className="lines-foot">
            <button id="add-line" type="button" className="btn-quiet"
              onClick={() => update({ lines: [...form.lines, emptyLine(data.defaultUnit, data.vatRates[0]?.code ?? '')] })}>
              <PlusIcon /> Adaugă linie
            </button>
            <FieldError id="e-lines" text={errors.lines} />
          </div>
        )}
      </section>

      <section aria-labelledby="h-tot">
        <div className="totals" aria-live="polite">
          <h2 id="h-tot" className="sr-only">Totaluri</h2>
          <div className="row"><span>Valoare fără TVA</span><span className="num">{money(shownTotals?.netTotal ?? 0)}</span></div>
          {shownTotals && shownTotals.vat.length > 0 ? shownTotals.vat.map((v) => (
            <div className="row" key={v.vatRateCode}>
              <span>TVA {v.label} <span className="muted num">(din {money(v.taxableAmount)})</span></span>
              <span className="num">{money(v.vatAmount)}</span>
            </div>
          )) : <div className="row"><span>TVA</span><span className="num">0.00</span></div>}
          <div className="row grand"><span className="lbl">Total plată</span><span className="val num">{money(shownTotals?.total ?? 0)} <span className="cur">{cur}</span></span></div>
          {form.currency !== 'RON' && shownRate && shownTotals && (
            <div className="equiv">
              <span><span className="muted">Echivalent în RON:</span> <strong className="num">{money(shownTotals.totalRon)} Lei</strong></span>
              {shownRate.fallback && <span className="label-tag warning"><WarnIcon size={12} /> Curs de rezervă</span>}
            </div>
          )}
          {previewError && <div className="err totals-err"><ErrorIcon size={16} /><span>{previewError}</span></div>}
        </div>
        {shownTotals && shownTotals.legalNotes.length > 0 && (
          <div className="mentions muted" aria-label="Mențiuni legale">{shownTotals.legalNotes.map((m) => <p key={m}>{m}</p>)}</div>
        )}
      </section>

      {!ro && (
        <div className="form-actions" role="group" aria-label="Acțiuni factură">
          <div className="pf-none">
            <button className="btn-quiet" type="button" disabled aria-describedby="pf-none-msg">Salvează ca proformă</button>
            <span className="hint" id="pf-none-msg">Nu există nicio serie de proformă. Adăugați una în Serii.</span>
          </div>
          <span className="spacer" />
          <button className="btn btn-inline" type="submit" disabled={busy} aria-busy={busy || undefined}>
            {busy ? 'Se emite…' : 'Emite factura'}
          </button>
        </div>
      )}

    </form>
    <NewClientDialog open={dialog} onClose={() => setDialog(false)} onCreated={(c) => { pickClient(c); setDialog(false); }} />
    </>
  );
}
