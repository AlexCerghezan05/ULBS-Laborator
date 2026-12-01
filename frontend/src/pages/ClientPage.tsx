import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router';
import {
  ApiError, getClient, listBalances, listInvoices, setClientActive, type Client, type ClientBalance, type InvoicePage,
} from '../api';
import { canWrite, useMe } from '../components/AppShell';
import NewClientDialog from '../components/NewClientDialog';
import { TYPE_LABEL } from '../clients';
import { countyName } from '../counties';
import { currencyLabel, date, money } from '../format';
import { CheckCircleIcon, ErrorIcon, PlusIcon, WarnIcon } from '../icons';
import { STATUS } from '../status';

// DS-p21-clients (mocks/DS-p21-clients.html), pagina clientului: datele curente, soldul (aceleași
// calcule ca Sold clienți, câte un rând pe monedă) și facturile lui (ca lista de facturi, 50 pe pagină).
// Editarea nu schimbă facturile emise (D-027). Fără ștergere: dezactivare cu confirmare, reactivare
// directă (D-071). Admin și Operator modifică; Contabilul doar citește (D-012).

type Load<T> = { kind: 'loading' } | { kind: 'error'; notFound?: boolean } | { kind: 'ready'; data: T };
type Notice = { kind: 'success' | 'danger'; title: string; text: string } | null;

export default function ClientPage() {
  const { id = '' } = useParams();
  const me = useMe();
  const writer = canWrite(me);
  const navigate = useNavigate();
  const location = useLocation();
  const [client, setClient] = useState<Load<Client>>({ kind: 'loading' });
  const [balances, setBalances] = useState<Load<ClientBalance[]>>({ kind: 'loading' });
  const [invoices, setInvoices] = useState<Load<InvoicePage>>({ kind: 'loading' });
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState<Notice>(
    (location.state as { saved?: string } | null)?.saved === 'created'
      ? { kind: 'success', title: 'Clientul a fost adăugat.', text: 'Îl puteți alege acum în formularul de factură.' } : null);
  const confirmRef = useRef<HTMLDialogElement>(null);

  const fetchClient = useCallback(() => {
    setClient({ kind: 'loading' });
    getClient(id).then((data) => setClient({ kind: 'ready', data }))
      .catch((e) => setClient({ kind: 'error', notFound: e instanceof ApiError && (e.status === 404 || e.status === 400) }));
    listBalances(undefined, Number(id)).then((data) => setBalances({ kind: 'ready', data })).catch(() => setBalances({ kind: 'error' }));
  }, [id]);

  const fetchInvoices = useCallback(() => {
    setInvoices({ kind: 'loading' });
    listInvoices({ clientId: Number(id), page }).then((data) => setInvoices({ kind: 'ready', data })).catch(() => setInvoices({ kind: 'error' }));
  }, [id, page]);

  useEffect(fetchClient, [fetchClient]);
  useEffect(fetchInvoices, [fetchInvoices]);
  useEffect(() => {
    const d = confirmRef.current;
    if (!d) return;
    if (confirming && !d.open) d.showModal();
    if (!confirming && d.open) d.close();
  }, [confirming]);

  async function changeActive(active: boolean) {
    if (client.kind !== 'ready') return;
    setBusy(true);
    setNotice(null);
    try {
      const data = await setClientActive(client.data.id, active);
      setClient({ kind: 'ready', data });
      setNotice({ kind: 'success', title: active ? 'Clientul a fost reactivat.' : 'Clientul a fost dezactivat.',
        text: active ? 'Apare din nou la căutarea din formularul de factură.' : 'Nu mai apare la căutarea din formularul de factură.' });
    } catch (e) {
      setNotice({ kind: 'danger', title: 'Modificarea nu s-a făcut.',
        text: e instanceof ApiError && e.status === 403 ? 'Contul dumneavoastră nu poate modifica clienți.' : 'Serverul nu a răspuns. Încercați din nou.' });
    }
    setConfirming(false);
    setBusy(false);
  }

  const back = <Link className="back" to="/clienti">← Clienți</Link>;

  if (client.kind === 'loading') {
    return (
      <div className="page wide">
        {back}
        <div aria-busy="true">
          <span className="sr-only" role="status">Se încarcă clientul…</span>
          <div className="sk-stack tight" aria-hidden="true">{Array.from({ length: 6 }, (_, i) => <span key={i} className="sk row" />)}</div>
        </div>
      </div>
    );
  }
  if (client.kind === 'error') {
    return (
      <div className="page wide">
        {back}
        <div className="banner danger" role="alert">
          <ErrorIcon />
          <div>
            {client.notFound
              ? <p><strong>Clientul nu există.</strong> Întoarceți-vă la lista de clienți.</p>
              : <p><strong>Clientul nu s-a încărcat.</strong> Serverul nu a răspuns. Verificați conexiunea și încercați din nou.</p>}
            {!client.notFound && <div className="actions"><button type="button" className="btn-secondary" onClick={fetchClient}>Încearcă din nou</button></div>}
          </div>
        </div>
      </div>
    );
  }

  const c = client.data;
  const company = c.type !== 'PF';

  return (
    <div className="page wide">
      {back}
      <div className="titlerow">
        <h1 className="client-title" title={c.name}>{c.name}</h1>
        <span className={`label-tag ${c.active ? 'success' : 'neutral'}`}>{c.active ? 'Activ' : 'Inactiv'}</span>
        <span className="spacer" />
        {writer && (
          <>
            <button type="button" className="btn-secondary" disabled={busy} onClick={() => { setNotice(null); setEditing(true); }}>Editați</button>
            {c.active
              ? <button type="button" className="btn-quiet danger" disabled={busy} onClick={() => setConfirming(true)}>Dezactivați</button>
              : <button type="button" className="btn-secondary" disabled={busy} onClick={() => changeActive(true)}>Reactivați</button>}
          </>
        )}
      </div>

      {notice && (
        <div className={`banner ${notice.kind}`} role={notice.kind === 'danger' ? 'alert' : 'status'}>
          {notice.kind === 'danger' ? <ErrorIcon /> : <CheckCircleIcon />}
          <p><strong>{notice.title}</strong> {notice.text}</p>
        </div>
      )}
      {!c.active && (
        <div className="banner warning" role="note">
          <WarnIcon size={20} />
          <p><strong>Client inactiv.</strong> Nu apare la căutarea din formularul de factură. Facturile lui rămân în aplicație.</p>
        </div>
      )}

      <div className="client-grid">
        <section className="panel" aria-labelledby="cd-h">
          <h2 id="cd-h">Date client</h2>
          <dl className="kv">
            <dt>Tip</dt><dd>{TYPE_LABEL[c.type]}</dd>
            {company ? (
              <>
                <dt>CIF</dt><dd className="num">{c.cif}</dd>
                <dt>Reg. com.</dt><dd className="num">{c.regCom ?? <span className="muted">—</span>}</dd>
              </>
            ) : (
              <><dt>CNP</dt><dd className="num">{c.cnp ?? <span className="muted">Necompletat (e-Factura primește 13 zerouri)</span>}</dd></>
            )}
            <dt>Adresă</dt><dd>{c.address}</dd>
            <dt>Localitate</dt><dd>{c.city}, {countyName(c.countyCode)}</dd>
            <dt>Email</dt><dd>{c.email ?? <span className="muted">—</span>}</dd>
          </dl>
          <p className="hint">Facturile emise păstrează datele clientului de la emitere; o editare nu le schimbă.</p>
        </section>

        <section className="panel" aria-labelledby="cs-h">
          <h2 id="cs-h">Sold</h2>
          {balances.kind === 'loading' && <div className="sk-stack tight" aria-hidden="true"><span className="sk row" /><span className="sk row" /></div>}
          {balances.kind === 'error' && <p className="muted" role="alert">Soldul nu s-a încărcat. Reîncărcați pagina.</p>}
          {balances.kind === 'ready' && balances.data.length === 0 && <p className="muted">Nicio factură emisă, deci niciun sold.</p>}
          {balances.kind === 'ready' && balances.data.map((b) => (
            <div key={b.currency} className="sold-row">
              <div className="sold">
                <div><span className="muted">Sold ({currencyLabel(b.currency)})</span>
                  <span className="big num">{money(b.balance)}</span>{b.balance < 0 && <span className="hint">de restituit</span>}</div>
                <div><span className="muted">din care restant</span><span className="big num">{money(b.overdue)}</span></div>
              </div>
              <p className="hint num">Facturat {money(b.invoiced)} · Storno {money(b.storno)} · Încasat {money(b.paid)}</p>
            </div>
          ))}
        </section>
      </div>

      <h2 className="section-h">Facturi</h2>
      {invoices.kind === 'loading' && (
        <div aria-busy="true"><span className="sr-only" role="status">Se încarcă facturile…</span>
          <div className="sk-stack tight" aria-hidden="true">{Array.from({ length: 3 }, (_, i) => <span key={i} className="sk row" />)}</div></div>
      )}
      {invoices.kind === 'error' && (
        <div className="banner danger" role="alert">
          <ErrorIcon />
          <div>
            <p><strong>Facturile nu s-au încărcat.</strong> Serverul nu a răspuns. Încercați din nou.</p>
            <div className="actions"><button type="button" className="btn-secondary" onClick={fetchInvoices}>Încearcă din nou</button></div>
          </div>
        </div>
      )}
      {invoices.kind === 'ready' && invoices.data.total === 0 && (
        <section className="empty dashed" aria-labelledby="ci-empty">
          <h2 id="ci-empty">Clientul nu are facturi</h2>
          <p className="muted">Facturile emise pentru acest client vor apărea aici.</p>
          {writer && c.active && <Link className="btn btn-inline" to="/facturi/noua"><PlusIcon /> Factură nouă</Link>}
        </section>
      )}
      {invoices.kind === 'ready' && invoices.data.total > 0 && (() => {
        const { items, total, pageSize } = invoices.data;
        const pages = Math.ceil(total / pageSize);
        return (
          <>
            <table className="list">
              <caption className="sr-only">Facturile clientului</caption>
              <thead>
                <tr><th scope="col">Număr</th><th scope="col">Data emiterii</th><th scope="col">Termen de plată</th>
                  <th scope="col" className="r">Total</th><th scope="col" className="r">Rest de plată</th><th scope="col">Status</th></tr>
              </thead>
              <tbody>
                {items.map((i) => (
                  <tr key={i.id}>
                    <td><Link className="num" to={`/facturi/${i.id}`}>{i.number}</Link></td>
                    <td className="num d" data-label="Emisă">{date(i.issueDate)}</td>
                    <td className="num d" data-label="Termen">{date(i.dueDate)}</td>
                    <td className="r num">{money(i.total)} {currencyLabel(i.currency)}</td>
                    <td className="r num d" data-label="Rest:">{i.remaining === null ? '—' : money(i.remaining)}</td>
                    <td className="st"><span className={`label-tag ${STATUS[i.status].tone}`}>{STATUS[i.status].label}</span></td>
                  </tr>
                ))}
              </tbody>
            </table>
            <div className="pager">
              <span className="muted">{pages > 1 ? `${page * pageSize + 1}–${page * pageSize + items.length} din ${total}`
                : `${total} ${total === 1 ? 'factură' : 'facturi'}`}</span>
              {pages > 1 && (
                <span className="pager-buttons">
                  <button type="button" className="btn-secondary" disabled={page === 0} onClick={() => setPage(page - 1)}>Anterioare</button>
                  <button type="button" className="btn-secondary" disabled={page >= pages - 1} onClick={() => setPage(page + 1)}>Următoare</button>
                </span>
              )}
            </div>
          </>
        );
      })()}

      {writer && (
        <>
          <NewClientDialog open={editing} client={c} onClose={() => setEditing(false)}
            onSaved={(data) => {
              setEditing(false);
              setClient({ kind: 'ready', data });
              setNotice({ kind: 'success', title: 'Clientul a fost salvat.', text: 'Facturile deja emise păstrează datele vechi.' });
            }}
            onOpenExisting={(other) => { setEditing(false); navigate(`/clienti/${other}`); }} />
          <dialog ref={confirmRef} className="dialog" role="alertdialog" aria-labelledby="cx-h" aria-describedby="cx-d" onClose={() => setConfirming(false)}>
            <div className="dialog-body">
              <h2 id="cx-h">Dezactivați clientul?</h2>
              <p id="cx-d">„{c.name}” nu va mai apărea la căutarea din formularul de factură. Facturile, încasările și soldul lui rămân. Clientul se poate reactiva oricând.</p>
              <div className="row">
                <button type="button" className="btn-secondary" onClick={() => setConfirming(false)} disabled={busy}>Renunțați</button>
                <button type="button" className="btn-danger" disabled={busy} aria-busy={busy || undefined} onClick={() => changeActive(false)}>
                  {busy ? 'Se dezactivează…' : 'Dezactivați'}
                </button>
              </div>
            </div>
          </dialog>
        </>
      )}
    </div>
  );
}
