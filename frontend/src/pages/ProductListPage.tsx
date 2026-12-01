import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { useSearchParams } from 'react-router';
import { getInvoiceForm, listProducts, type ListedProduct, type ProductPage, type VatRate } from '../api';
import { canWrite, useMe } from '../components/AppShell';
import ProductDialog from '../components/ProductDialog';
import { price } from '../format';
import { CheckCircleIcon, ErrorIcon, PlusIcon, SearchIcon } from '../icons';

// DS-p21-products (mocks/DS-p21-products.html): catalogul de produse și servicii, 50 pe pagină, cu
// căutare după denumire și, la cerere, cele inactive. Admin și Operator adaugă și editează; Contabilul
// doar citește (D-012). Prețul e cu TVA (D-055). Fără ștergere, doar „Activ” debifat (D-071).

type Load = { kind: 'loading' } | { kind: 'error' } | { kind: 'ready'; data: ProductPage };
type Dialog = { product: ListedProduct | null } | null;

export default function ProductListPage() {
  const me = useMe();
  const writer = canWrite(me);
  const [params, setParams] = useSearchParams();
  const q = params.get('q') ?? '';
  const inactive = params.get('inactive') === '1';
  const page = Math.max(0, Number(params.get('pagina') ?? '1') - 1 || 0);
  const [load, setLoad] = useState<Load>({ kind: 'loading' });
  const [draft, setDraft] = useState(q);
  const [dialog, setDialog] = useState<Dialog>(null);
  const [vatRates, setVatRates] = useState<VatRate[]>([]);
  const [notice, setNotice] = useState<string | null>(null);

  const fetchPage = useCallback((quiet = false) => {
    if (!quiet) setLoad({ kind: 'loading' });
    listProducts({ q, inactive, page })
      .then((data) => setLoad({ kind: 'ready', data }))
      .catch(() => setLoad({ kind: 'error' }));
  }, [q, inactive, page]);

  useEffect(() => fetchPage(), [fetchPage]);
  useEffect(() => setDraft(q), [q]);
  useEffect(() => {
    if (writer) getInvoiceForm().then((f) => setVatRates(f.vatRates)).catch(() => setVatRates([]));
  }, [writer]);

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

  function open(product: ListedProduct | null) {
    setNotice(null);
    setDialog({ product });
  }

  const busy = load.kind === 'loading';
  const addButton = writer && (
    <button type="button" className="btn btn-inline" onClick={() => open(null)} disabled={vatRates.length === 0}><PlusIcon /> Produs nou</button>
  );

  const filters = (
    <form className="filters" role="search" aria-label="Caută produse" onSubmit={apply}>
      <div className="field client">
        <label htmlFor="p-q">Caută</label>
        <div className="input-icon"><SearchIcon />
          <input id="p-q" className="input" placeholder="Denumire" value={draft} disabled={busy} onChange={(e) => setDraft(e.target.value)} />
        </div>
      </div>
      <button className="btn-secondary" type="submit" disabled={busy}>Caută</button>
      <label className="check">
        <input type="checkbox" checked={inactive} disabled={busy} onChange={(e) => update({ inactive: e.target.checked, page: 0 })} /> Arată și produsele inactive
      </label>
      {q && <button className="btn-quiet" type="button" onClick={() => { setDraft(''); update({ q: '', page: 0 }); }}>Șterge căutarea</button>}
    </form>
  );

  let body;
  if (load.kind === 'loading') {
    body = (
      <>
        {filters}
        <div aria-busy="true">
          <span className="sr-only" role="status">Se încarcă produsele…</span>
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
            <p><strong>Nu am putut încărca lista de produse.</strong> Serverul nu răspunde. Verificați conexiunea, apoi încercați din nou.</p>
            <div className="actions"><button type="button" className="btn-secondary" onClick={() => fetchPage()}>Reîncercați</button></div>
          </div>
        </div>
      </>
    );
  } else if (load.data.total === 0 && !q && !inactive) {
    body = (
      <section className="empty dashed" aria-labelledby="empty-h">
        <h2 id="empty-h">Niciun produs încă</h2>
        <p className="muted">Produsele și serviciile adăugate aici se pot alege pe liniile facturii, cu denumirea, U.M., prețul și cota completate.</p>
        {addButton}
      </section>
    );
  } else if (load.data.items.length === 0) {
    body = (
      <>
        {filters}
        <section className="empty dashed" aria-labelledby="empty-h">
          <h2 id="empty-h">{q ? `Niciun produs pentru „${q}”` : 'Niciun produs'}</h2>
          <p className="muted">{inactive ? 'Schimbați denumirea căutată.' : 'Produsele inactive apar doar cu „Arată și produsele inactive”.'}</p>
          {q && <button type="button" className="btn-secondary" onClick={() => { setDraft(''); update({ q: '', page: 0 }); }}>Șterge căutarea</button>}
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
          <caption className="sr-only">Produse și servicii</caption>
          <thead>
            <tr>
              <th scope="col">Denumire</th><th scope="col">U.M.</th><th scope="col" className="r">Preț cu TVA (RON)</th>
              <th scope="col">Cotă TVA</th><th scope="col">Stare</th>
              {writer && <th scope="col"><span className="sr-only">Acțiuni</span></th>}
            </tr>
          </thead>
          <tbody>
            {items.map((p) => (
              <tr key={p.id} className={p.active ? undefined : 'inactive'}>
                <td className="nm" title={p.name}>{p.name}</td>
                <td data-l="U.M.">{p.unit}</td>
                <td className="r num" data-l="Preț cu TVA">{price(p.grossUnitPrice)}</td>
                <td data-l="Cotă TVA">{Number(p.vatPercent)}%</td>
                <td data-l="Stare"><span className={`label-tag ${p.active ? 'success' : 'neutral'}`}>{p.active ? 'Activ' : 'Inactiv'}</span></td>
                {writer && (
                  <td className="act">
                    <button type="button" className="btn-quiet" onClick={() => open(p)} disabled={vatRates.length === 0}
                      aria-label={`Editați: ${p.name}`}>Editați</button>
                  </td>
                )}
              </tr>
            ))}
          </tbody>
        </table>
        <div className="pager">
          <span className="muted">{pages > 1 ? `${first}–${last} din ${total}` : `${total} ${total === 1 ? 'produs' : 'produse'}`}</span>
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
      <div className="titlerow"><h1>Produse și servicii</h1><span className="spacer" />{load.kind === 'ready' && (load.data.total > 0 || q || inactive) && addButton}</div>
      {notice && (
        <div className="banner success" role="status"><CheckCircleIcon /><p><strong>{notice}</strong> Facturile deja emise păstrează denumirea, prețul și cota de la emitere.</p></div>
      )}
      {body}
      {writer && (
        <ProductDialog open={dialog !== null} product={dialog?.product} vatRates={vatRates} onClose={() => setDialog(null)}
          onSaved={(p, created) => {
            setDialog(null);
            setNotice(created ? `Produsul „${p.name}” a fost adăugat.` : `Produsul „${p.name}” a fost salvat.`);
            fetchPage(true);
          }} />
      )}
    </div>
  );
}
