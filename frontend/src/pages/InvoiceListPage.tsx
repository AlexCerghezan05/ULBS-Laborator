import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router';
import { downloadFile, listInvoices, type InvoicePage } from '../api';
import { canWrite, useMe } from '../components/AppShell';
import { date, money } from '../format';
import { DownloadIcon, ErrorIcon, PlusIcon, SearchIcon } from '../icons';
import { STATUS } from '../status';
import { canExportXml, xmlExportPath } from '../xmlExport';

// DS-p21-invoice-list (mocks/DS-p21-invoice-list.html): facturile, cele mai noi primele, 50 pe
// pagină, cu filtrele de bază (client, perioadă) în adresa paginii. „Export XML” (D-009): arhiva ZIP
// pentru filtrele aplicate, doar cu perioada aleasă. Statusul (A1) ca etichetă cu text și restul de
// plată; storno-urile apar cu eticheta „Storno” și totalul negativ.

type Load = { kind: 'loading' } | { kind: 'error' } | { kind: 'ready'; data: InvoicePage };

export default function InvoiceListPage() {
  const me = useMe();
  const [params, setParams] = useSearchParams();
  const q = params.get('q') ?? '';
  const from = params.get('de-la') ?? '';
  const to = params.get('pana-la') ?? '';
  const page = Math.max(0, Number(params.get('pagina') ?? '1') - 1 || 0);
  const [load, setLoad] = useState<Load>({ kind: 'loading' });
  const [draft, setDraft] = useState({ q, from, to });
  const [xml, setXml] = useState<'idle' | 'busy' | 'error'>('idle');

  const fetchPage = useCallback(() => {
    setLoad({ kind: 'loading' });
    listInvoices({ q, from, to, page })
      .then((data) => setLoad({ kind: 'ready', data }))
      .catch(() => setLoad({ kind: 'error' }));
  }, [q, from, to, page]);

  useEffect(fetchPage, [fetchPage]);
  useEffect(() => setDraft({ q, from, to }), [q, from, to]);

  const filtered = Boolean(q || from || to);

  function apply(e: FormEvent) {
    e.preventDefault();
    const next: Record<string, string> = {};
    if (draft.q.trim()) next.q = draft.q.trim();
    if (draft.from) next['de-la'] = draft.from;
    if (draft.to) next['pana-la'] = draft.to;
    setParams(next);
  }

  function goTo(p: number) {
    const next = new URLSearchParams(params);
    if (p === 0) next.delete('pagina');
    else next.set('pagina', String(p + 1));
    setParams(next);
  }

  const newButton = canWrite(me) && (
    <Link className="btn btn-inline" to="/facturi/noua"><PlusIcon /> Factură nouă</Link>
  );

  const busy = load.kind === 'loading';
  const exportable = canExportXml({ from, to, count: load.kind === 'ready' ? load.data.items.length : 0 });

  function exportXml() {
    setXml('busy');
    downloadFile(xmlExportPath({ q, from, to }), `facturi_${from}_${to}.zip`)
      .then(() => setXml('idle'))
      .catch(() => setXml('error'));
  }

  const filters = (
    <form className="filters" role="search" aria-label="Filtre facturi" onSubmit={apply}>
      <div className="field client">
        <label htmlFor="f-client">Client</label>
        <div className="input-icon"><SearchIcon />
          <input id="f-client" className="input" placeholder="Denumire sau CIF" value={draft.q} disabled={busy}
            onChange={(e) => setDraft({ ...draft, q: e.target.value })} />
        </div>
      </div>
      <div className="field">
        <label htmlFor="f-from">De la</label>
        <input id="f-from" type="date" className="input num" value={draft.from} disabled={busy}
          onChange={(e) => setDraft({ ...draft, from: e.target.value })} />
      </div>
      <div className="field">
        <label htmlFor="f-to">Până la</label>
        <input id="f-to" type="date" className="input num" value={draft.to} disabled={busy}
          onChange={(e) => setDraft({ ...draft, to: e.target.value })} />
      </div>
      <button className="btn-secondary" type="submit" disabled={busy}>Filtrează</button>
      <button className="btn-secondary" type="button" disabled={busy || !exportable || xml === 'busy'}
        aria-describedby={from && to ? undefined : 'xml-hint'} onClick={exportXml}><DownloadIcon /> Export XML</button>
      {filtered && <button className="btn-quiet" type="button" onClick={() => setParams({})}>Șterge filtrele</button>}
    </form>
  );

  const exportNotes = (
    <>
      {!(from && to) && !busy && (
        <p className="hint" id="xml-hint">Pentru „Export XML” alegeți perioada (De la, Până la) și apăsați „Filtrează”: se descarcă o arhivă ZIP cu XML-ul fiecărei facturi din listă.</p>
      )}
      {xml === 'error' && (
        <div className="banner danger" role="alert">
          <ErrorIcon />
          <div><p><strong>Exportul XML nu s-a descărcat.</strong> Serverul nu a răspuns. Încercați din nou.</p></div>
        </div>
      )}
    </>
  );

  let body;
  if (load.kind === 'loading') {
    body = (
      <>
        {filters}
        <div aria-busy="true">
          <span className="sr-only" role="status">Se încarcă facturile…</span>
          <div className="sk-stack tight" aria-hidden="true">{Array.from({ length: 6 }, (_, i) => <span key={i} className="sk row" />)}</div>
        </div>
      </>
    );
  } else if (load.kind === 'error') {
    body = (
      <>
        {filters}
        {exportNotes}
        <div className="banner danger" role="alert">
          <ErrorIcon />
          <div>
            <p><strong>Lista facturilor nu s-a încărcat.</strong> Serverul nu a răspuns. Verificați conexiunea și încercați din nou.</p>
            <div className="actions"><button type="button" className="btn-secondary" onClick={fetchPage}>Încearcă din nou</button></div>
          </div>
        </div>
      </>
    );
  } else if (load.data.total === 0 && !filtered) {
    body = (
      <section className="empty dashed" aria-labelledby="empty-h">
        <h2 id="empty-h">Nicio factură emisă încă</h2>
        <p className="muted">Facturile emise apar aici, cele mai noi primele.</p>
        {newButton}
      </section>
    );
  } else if (load.data.items.length === 0) {
    body = (
      <>
        {filters}
        <section className="empty dashed" aria-labelledby="empty-h">
          <h2 id="empty-h">Nicio factură pentru aceste filtre</h2>
          <p className="muted">Schimbați clientul sau perioada.</p>
          <button type="button" className="btn-secondary" onClick={() => setParams({})}>Șterge filtrele</button>
        </section>
      </>
    );
  } else {
    const { items, total, pageSize } = load.data;
    const first = page * pageSize + 1;
    const last = page * pageSize + items.length;
    const pages = Math.ceil(total / pageSize);
    body = (
      <>
        {filters}
        {exportNotes}
        <table className="list">
          <caption className="sr-only">Facturi emise</caption>
          <thead>
            <tr><th scope="col">Număr</th><th scope="col">Data emiterii</th><th scope="col">Termen de plată</th><th scope="col">Client</th><th scope="col" className="r">Total</th><th scope="col" className="r">Rest de plată</th><th scope="col">Status</th></tr>
          </thead>
          <tbody>
            {items.map((i) => (
              <tr key={i.id}>
                <td><Link className="num" to={`/facturi/${i.id}`}>{i.number}</Link></td>
                <td className="num d" data-label="Emisă">{date(i.issueDate)}</td>
                <td className="num d" data-label="Termen">{date(i.dueDate)}</td>
                <td className="cl" title={i.clientName}>{i.clientName}</td>
                <td className="r num">{money(i.total)} {i.currency === 'RON' ? 'Lei' : i.currency}</td>
                <td className="r num d" data-label="Rest:">{i.remaining === null ? '—' : money(i.remaining)}</td>
                <td className="st"><span className={`label-tag ${STATUS[i.status].tone}`}>{STATUS[i.status].label}</span></td>
              </tr>
            ))}
          </tbody>
        </table>
        <div className="pager">
          <span className="muted">{pages > 1 ? `${first}–${last} din ${total}` : `${total} ${total === 1 ? 'factură' : 'facturi'}`}</span>
          {pages > 1 && (
            <span className="pager-buttons">
              <button type="button" className="btn-secondary" disabled={page === 0} onClick={() => goTo(page - 1)}>Anterioare</button>
              <button type="button" className="btn-secondary" disabled={page >= pages - 1} onClick={() => goTo(page + 1)}>Următoare</button>
            </span>
          )}
        </div>
      </>
    );
  }

  return (
    <div className="page wide">
      <div className="titlerow"><h1>Facturi</h1><span className="spacer" />{newButton}</div>
      {body}
    </div>
  );
}
