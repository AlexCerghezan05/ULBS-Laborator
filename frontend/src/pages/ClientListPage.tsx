import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router';
import { listClients, type ClientPage } from '../api';
import { canWrite, useMe } from '../components/AppShell';
import NewClientDialog from '../components/NewClientDialog';
import { TYPE_LABEL } from '../clients';
import { countyName } from '../counties';
import { ErrorIcon, PlusIcon, SearchIcon } from '../icons';

// DS-p21-clients (mocks/DS-p21-clients.html), lista: clienții după denumire, 50 pe pagină, cu căutare
// după denumire, CIF sau CNP și, la cerere, cei inactivi. Denumirea deschide pagina clientului.
// Admin și Operator adaugă; Contabilul doar citește (D-012).

type Load = { kind: 'loading' } | { kind: 'error' } | { kind: 'ready'; data: ClientPage };

export default function ClientListPage() {
  const me = useMe();
  const writer = canWrite(me);
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const q = params.get('q') ?? '';
  const inactive = params.get('inactive') === '1';
  const page = Math.max(0, Number(params.get('pagina') ?? '1') - 1 || 0);
  const [load, setLoad] = useState<Load>({ kind: 'loading' });
  const [draft, setDraft] = useState(q);
  const [creating, setCreating] = useState(false);

  const fetchPage = useCallback(() => {
    setLoad({ kind: 'loading' });
    listClients({ q, inactive, page })
      .then((data) => setLoad({ kind: 'ready', data }))
      .catch(() => setLoad({ kind: 'error' }));
  }, [q, inactive, page]);

  useEffect(fetchPage, [fetchPage]);
  useEffect(() => setDraft(q), [q]);

  function update(next: { q?: string; inactive?: boolean; page?: number }) {
    const p = new URLSearchParams();
    const nq = next.q ?? q;
    if (nq) p.set('q', nq);
    if (next.inactive ?? inactive) p.set('inactive', '1');
    if (next.page) p.set('pagina', String(next.page + 1));
    setParams(p);
  }

  function apply(e: FormEvent) {
    e.preventDefault();
    update({ q: draft.trim(), page: 0 });
  }

  const busy = load.kind === 'loading';
  const empty = load.kind === 'ready' && load.data.total === 0 && !q && !inactive;
  const addButton = writer && (
    <button type="button" className="btn btn-inline" onClick={() => setCreating(true)}><PlusIcon /> Client nou</button>
  );
  const clearSearch = () => { setDraft(''); update({ q: '', page: 0 }); };

  const filters = (
    <form className="filters" role="search" aria-label="Caută clienți" onSubmit={apply}>
      <div className="field client">
        <label htmlFor="c-q">Caută</label>
        <div className="input-icon"><SearchIcon />
          <input id="c-q" className="input" placeholder="Denumire, CIF sau CNP" value={draft} disabled={busy} onChange={(e) => setDraft(e.target.value)} />
        </div>
      </div>
      <button className="btn-secondary" type="submit" disabled={busy}>Caută</button>
      <label className="check">
        <input type="checkbox" checked={inactive} disabled={busy} onChange={(e) => update({ inactive: e.target.checked, page: 0 })} /> Arată și clienții inactivi
      </label>
      {q && <button className="btn-quiet" type="button" onClick={clearSearch}>Șterge căutarea</button>}
    </form>
  );

  let body;
  if (load.kind === 'loading') {
    body = (
      <>
        {filters}
        <div aria-busy="true">
          <span className="sr-only" role="status">Se încarcă clienții…</span>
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
            <p><strong>Nu am putut încărca lista de clienți.</strong> Serverul nu răspunde. Verificați conexiunea, apoi încercați din nou.</p>
            <div className="actions"><button type="button" className="btn-secondary" onClick={fetchPage}>Reîncercați</button></div>
          </div>
        </div>
      </>
    );
  } else if (empty) {
    body = (
      <section className="empty dashed" aria-labelledby="empty-h">
        <h2 id="empty-h">Niciun client încă</h2>
        <p className="muted">Clienții adăugați aici sau din formularul de factură apar în această listă.</p>
        {addButton}
      </section>
    );
  } else if (load.data.items.length === 0) {
    body = (
      <>
        {filters}
        <section className="empty dashed" aria-labelledby="empty-h">
          <h2 id="empty-h">{q ? `Niciun client pentru „${q}”` : 'Niciun client'}</h2>
          <p className="muted">Căutați după denumire, CIF sau CNP.{inactive ? '' : ' Clienții inactivi apar doar cu „Arată și clienții inactivi”.'}</p>
          {q && <button type="button" className="btn-secondary" onClick={clearSearch}>Șterge căutarea</button>}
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
        <table className="list users catalog">
          <caption className="sr-only">Clienți</caption>
          <thead>
            <tr><th scope="col">Denumire</th><th scope="col">Tip</th><th scope="col">CIF / CNP</th><th scope="col">Localitate</th><th scope="col">Stare</th></tr>
          </thead>
          <tbody>
            {items.map((c) => {
              const place = `${c.city}, ${countyName(c.countyCode)}`;
              return (
                <tr key={c.id} className={c.active ? undefined : 'inactive'}>
                  <td className="nm" title={c.name}><Link to={`/clienti/${c.id}`}>{c.name}</Link></td>
                  <td data-l="Tip">{TYPE_LABEL[c.type]}</td>
                  <td className="num" data-l={c.type === 'PF' ? 'CNP' : 'CIF'}>{(c.type === 'PF' ? c.cnp : c.cif) ?? <span className="muted">—</span>}</td>
                  <td className="un" data-l="Localitate" title={place}>{place}</td>
                  <td data-l="Stare"><span className={`label-tag ${c.active ? 'success' : 'neutral'}`}>{c.active ? 'Activ' : 'Inactiv'}</span></td>
                </tr>
              );
            })}
          </tbody>
        </table>
        <div className="pager">
          <span className="muted">{pages > 1 ? `${first}–${last} din ${total}` : `${total} ${total === 1 ? 'client' : 'clienți'}`}</span>
          {pages > 1 && (
            <span className="pager-buttons">
              <button type="button" className="btn-secondary" disabled={page === 0} onClick={() => update({ page: page - 1 })}>Anterioare</button>
              <button type="button" className="btn-secondary" disabled={page >= pages - 1} onClick={() => update({ page: page + 1 })}>Următoare</button>
            </span>
          )}
        </div>
      </>
    );
  }

  return (
    <div className="page wide">
      <div className="titlerow"><h1>Clienți</h1><span className="spacer" />{load.kind === 'ready' && !empty && addButton}</div>
      {body}
      {writer && (
        <NewClientDialog open={creating} onClose={() => setCreating(false)}
          onSaved={(c) => { setCreating(false); navigate(`/clienti/${c.id}`, { state: { saved: 'created' } }); }}
          onOpenExisting={(id) => { setCreating(false); navigate(`/clienti/${id}`); }} />
      )}
    </div>
  );
}
