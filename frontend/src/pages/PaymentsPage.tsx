import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router';
import { listPayments, type PaymentListItem } from '../api';
import { date, money } from '../format';
import { ErrorIcon, SearchIcon } from '../icons';

// DS-p21-payments (mocks/DS-p21-payments.html), lista: toate încasările, cele mai noi primele, cu
// filtrele din lista facturilor (client, perioadă după data încasării) în adresa paginii; totalul
// e suma celor afișate. Toate rolurile citesc (D-012); încasarea se înregistrează din pagina facturii.

type Load = { kind: 'loading' } | { kind: 'error' } | { kind: 'ready'; items: PaymentListItem[] };

export default function PaymentsPage() {
  const [params, setParams] = useSearchParams();
  const q = params.get('q') ?? '';
  const from = params.get('de-la') ?? '';
  const to = params.get('pana-la') ?? '';
  const [load, setLoad] = useState<Load>({ kind: 'loading' });
  const [draft, setDraft] = useState({ q, from, to });

  const fetchList = useCallback(() => {
    setLoad({ kind: 'loading' });
    listPayments({ q, from, to })
      .then((items) => setLoad({ kind: 'ready', items }))
      .catch(() => setLoad({ kind: 'error' }));
  }, [q, from, to]);

  useEffect(fetchList, [fetchList]);
  useEffect(() => setDraft({ q, from, to }), [q, from, to]);

  const filtered = Boolean(q || from || to);
  const busy = load.kind === 'loading';

  function apply(e: FormEvent) {
    e.preventDefault();
    const next: Record<string, string> = {};
    if (draft.q.trim()) next.q = draft.q.trim();
    if (draft.from) next['de-la'] = draft.from;
    if (draft.to) next['pana-la'] = draft.to;
    setParams(next);
  }

  const filters = (
    <form className="filters" role="search" aria-label="Filtre încasări" onSubmit={apply}>
      <div className="field client">
        <label htmlFor="p-client">Client</label>
        <div className="input-icon"><SearchIcon />
          <input id="p-client" className="input" placeholder="Denumire sau CIF" value={draft.q} disabled={busy}
            onChange={(e) => setDraft({ ...draft, q: e.target.value })} />
        </div>
      </div>
      <div className="field">
        <label htmlFor="p-from">De la</label>
        <input id="p-from" type="date" className="input num" value={draft.from} disabled={busy} onChange={(e) => setDraft({ ...draft, from: e.target.value })} />
      </div>
      <div className="field">
        <label htmlFor="p-to">Până la</label>
        <input id="p-to" type="date" className="input num" value={draft.to} disabled={busy} onChange={(e) => setDraft({ ...draft, to: e.target.value })} />
      </div>
      <button className="btn-secondary" type="submit" disabled={busy}>Filtrează</button>
      {filtered && <button className="btn-quiet" type="button" onClick={() => setParams({})}>Șterge filtrele</button>}
    </form>
  );

  let body;
  if (load.kind === 'loading') {
    body = (
      <>
        {filters}
        <div aria-busy="true">
          <span className="sr-only" role="status">Se încarcă încasările…</span>
          <div className="sk-stack tight" aria-hidden="true">{Array.from({ length: 5 }, (_, i) => <span key={i} className="sk row" />)}</div>
        </div>
      </>
    );
  } else if (load.kind === 'error') {
    body = (
      <>
        {filters}
        <div className="banner danger" role="alert">
          <ErrorIcon />
          <div>
            <p><strong>Lista încasărilor nu s-a încărcat.</strong> Serverul nu a răspuns. Verificați conexiunea și încercați din nou.</p>
            <div className="actions"><button type="button" className="btn-secondary" onClick={fetchList}>Încearcă din nou</button></div>
          </div>
        </div>
      </>
    );
  } else if (load.items.length === 0 && !filtered) {
    body = (
      <section className="empty dashed" aria-labelledby="empty-h">
        <h2 id="empty-h">Nicio încasare înregistrată încă</h2>
        <p className="muted">Încasările se înregistrează din pagina facturii, cu „Înregistrează încasare”, și apar aici.</p>
        <Link className="btn-secondary" to="/facturi">Mergi la facturi</Link>
      </section>
    );
  } else if (load.items.length === 0) {
    body = (
      <>
        {filters}
        <section className="empty dashed" aria-labelledby="empty-h">
          <h2 id="empty-h">Nicio încasare pentru aceste filtre</h2>
          <p className="muted">Schimbați clientul sau perioada.</p>
          <button type="button" className="btn-secondary" onClick={() => setParams({})}>Șterge filtrele</button>
        </section>
      </>
    );
  } else {
    const items = load.items;
    // Suma pe monede: clientul real încasează doar în RON (D-028), dar facturile de test pot fi în altă monedă.
    const sums = new Map<string, number>();
    for (const p of items) sums.set(p.currency, Math.round(((sums.get(p.currency) ?? 0) + p.amount) * 100) / 100);
    const cur = (c: string) => (c === 'RON' ? 'Lei' : c);
    body = (
      <>
        {filters}
        <table className="list">
          <caption className="sr-only">Încasări</caption>
          <thead>
            <tr><th scope="col">Data</th><th scope="col">Factura</th><th scope="col">Client</th><th scope="col">Mod</th><th scope="col">Chitanță</th><th scope="col" className="r">Sumă</th></tr>
          </thead>
          <tbody>
            {items.map((p) => (
              <tr key={p.id}>
                <td className="num">{date(p.paidOn)}</td>
                <td><Link className="num" to={`/facturi/${p.invoiceId}`}>{p.invoiceNumber}</Link></td>
                <td className="cl" title={p.clientName}>{p.clientName}</td>
                <td className="d" data-label="Mod:">{p.method === 'NUMERAR' ? 'Numerar' : 'Transfer'}</td>
                <td className="num d" data-label="Chitanță:">{p.receiptNumber ?? '—'}</td>
                <td className="r num">{money(p.amount)} {cur(p.currency)}</td>
              </tr>
            ))}
          </tbody>
          <tfoot>
            <tr><td colSpan={5}>Total încasat ({items.length})</td>
              <td className="r num">{[...sums].map(([c, v]) => `${money(v)} ${cur(c)}`).join(' · ')}</td></tr>
          </tfoot>
        </table>
      </>
    );
  }

  return (
    <div className="page wide">
      <div className="titlerow"><h1>Încasări</h1></div>
      {body}
    </div>
  );
}
