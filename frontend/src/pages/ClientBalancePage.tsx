import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router';
import { listBalances, type ClientBalance } from '../api';
import { money } from '../format';
import { ErrorIcon, SearchIcon } from '../icons';
import { STATUS } from '../status';

// DS-p21-client-balance (mocks/DS-p21-client-balance.html): soldul fiecărui client care are facturi,
// cel mai mare primul: facturat + storno − încasat (CONTEXT.md „Sold client”); negativ = de restituit.
// „Din care restant” e restul facturilor cu termenul depășit (A1). Denumirea deschide lista facturilor lui (A2).

type Load = { kind: 'loading' } | { kind: 'error' } | { kind: 'ready'; items: ClientBalance[] };

const sum = (items: ClientBalance[], k: keyof ClientBalance) =>
  Math.round(items.reduce((s, b) => s + (b[k] as number), 0) * 100) / 100;

export default function ClientBalancePage() {
  const [params, setParams] = useSearchParams();
  const q = params.get('q') ?? '';
  const [load, setLoad] = useState<Load>({ kind: 'loading' });
  const [draft, setDraft] = useState(q);

  const fetchList = useCallback(() => {
    setLoad({ kind: 'loading' });
    listBalances(q || undefined)
      .then((items) => setLoad({ kind: 'ready', items }))
      .catch(() => setLoad({ kind: 'error' }));
  }, [q]);

  useEffect(fetchList, [fetchList]);
  useEffect(() => setDraft(q), [q]);

  function apply(e: FormEvent) {
    e.preventDefault();
    setParams(draft.trim() ? { q: draft.trim() } : {});
  }

  const busy = load.kind === 'loading';
  const search = (
    <form className="filters" role="search" aria-label="Caută client" onSubmit={apply}>
      <div className="field client">
        <label htmlFor="b-client">Client</label>
        <div className="input-icon"><SearchIcon />
          <input id="b-client" className="input" placeholder="Denumire sau CIF" value={draft} disabled={busy} onChange={(e) => setDraft(e.target.value)} />
        </div>
      </div>
      <button className="btn-secondary" type="submit" disabled={busy}>Caută</button>
      {q && <button className="btn-quiet" type="button" onClick={() => setParams({})}>Șterge căutarea</button>}
    </form>
  );

  let body;
  if (load.kind === 'loading') {
    body = (
      <>
        {search}
        <div aria-busy="true">
          <span className="sr-only" role="status">Se încarcă soldurile…</span>
          <div className="sk-stack tight" aria-hidden="true">{Array.from({ length: 5 }, (_, i) => <span key={i} className="sk row" />)}</div>
        </div>
      </>
    );
  } else if (load.kind === 'error') {
    body = (
      <>
        {search}
        <div className="banner danger" role="alert">
          <ErrorIcon />
          <div>
            <p><strong>Soldurile nu s-au încărcat.</strong> Serverul nu a răspuns. Verificați conexiunea și încercați din nou.</p>
            <div className="actions"><button type="button" className="btn-secondary" onClick={fetchList}>Încearcă din nou</button></div>
          </div>
        </div>
      </>
    );
  } else if (load.items.length === 0 && !q) {
    body = (
      <section className="empty dashed" aria-labelledby="empty-h">
        <h2 id="empty-h">Niciun sold încă</h2>
        <p className="muted">Soldul fiecărui client apare aici după prima factură emisă.</p>
        <Link className="btn-secondary" to="/facturi">Mergi la facturi</Link>
      </section>
    );
  } else if (load.items.length === 0) {
    body = (
      <>
        {search}
        <section className="empty dashed" aria-labelledby="empty-h">
          <h2 id="empty-h">Niciun client cu facturi pentru această căutare</h2>
          <p className="muted">Schimbați denumirea sau CIF-ul.</p>
          <button type="button" className="btn-secondary" onClick={() => setParams({})}>Șterge căutarea</button>
        </section>
      </>
    );
  } else {
    const items = load.items;
    const single = new Set(items.map((b) => b.currency)).size === 1;
    const cur = (c: string) => (c === 'RON' ? 'Lei' : c);
    body = (
      <>
        {search}
        <table className="list">
          <caption className="sr-only">Sold per client</caption>
          <thead>
            <tr><th scope="col">Client</th><th scope="col" className="r">Facturat</th><th scope="col" className="r">Storno</th>
              <th scope="col" className="r">Încasat</th><th scope="col" className="r">Sold</th><th scope="col" className="r">Din care restant</th></tr>
          </thead>
          <tbody>
            {items.map((b) => (
              <tr key={`${b.clientId}-${b.currency}`}>
                <td className="cl" title={b.name}><Link to={`/facturi?${new URLSearchParams({ q: b.name })}`}>{b.name}</Link></td>
                <td className="r num d" data-label="Facturat:">{money(b.invoiced)}</td>
                <td className="r num d" data-label="Storno:">{money(b.storno)}</td>
                <td className="r num d" data-label="Încasat:">{money(b.paid)}</td>
                <td className="r num" data-label="Sold">
                  {b.balance < 0 ? <>{money(b.balance)} {cur(b.currency)}<div className="hint">de restituit</div></>
                    : <strong>{money(b.balance)} {cur(b.currency)}</strong>}
                </td>
                <td className="r num st" data-label="Restant">
                  {b.overdue > 0 ? <><span className={`label-tag ${STATUS.RESTANTA.tone}`}>{STATUS.RESTANTA.label}</span> {money(b.overdue)}</>
                    : <span className="muted">—</span>}
                </td>
              </tr>
            ))}
          </tbody>
          {single && (
            <tfoot>
              <tr><td>Total ({items.length} {items.length === 1 ? 'client' : 'clienți'})</td>
                <td className="r num">{money(sum(items, 'invoiced'))}</td><td className="r num">{money(sum(items, 'storno'))}</td>
                <td className="r num">{money(sum(items, 'paid'))}</td><td className="r num">{money(sum(items, 'balance'))}</td>
                <td className="r num">{money(sum(items, 'overdue'))}</td></tr>
            </tfoot>
          )}
        </table>
        <p className="hint">Sold = facturat + storno − încasat, în {cur(items[0].currency)}. Clientul deschide lista facturilor lui.</p>
      </>
    );
  }

  return (
    <div className="page wide">
      <div className="titlerow"><h1>Sold clienți</h1></div>
      {body}
    </div>
  );
}
