import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router';
import { ApiError, downloadFile, getInvoice, type InvoiceView, type Party } from '../api';
import { countyName } from '../counties';
import { date, money, price } from '../format';
import { DownloadIcon, ErrorIcon } from '../icons';
import { invoiceXmlPath } from '../xmlExport';

// DS-p21-invoice-view (mocks/DS-p21-invoice-view.html), varianta simplă: factura emisă, read-only,
// în ordinea SmartBill; datele sunt copia de la emitere (D-027). „Descarcă XML” (D-009) pentru toate
// rolurile (D-012); PDF-ul, storno-ul și încasarea vin în pașii lor.

type Load = { kind: 'loading' } | { kind: 'notFound' } | { kind: 'error' } | { kind: 'ready'; inv: InvoiceView };

function PartyBlock({ title, p }: { title: string; p: Party }) {
  const rows: [string, string][] = [];
  if (p.cif) rows.push(['CIF', p.cif]);
  if (p.type === 'PF') rows.push(['CNP', p.cnp ?? '—']);
  if (p.regCom) rows.push(['Reg. com.', p.regCom]);
  rows.push(['Adresă', `${p.address}, ${p.city}, Județ: ${countyName(p.countyCode)}`]);
  if (p.iban) rows.push(['IBAN', p.iban]);
  if (p.bank) rows.push(['Banca', p.bank]);
  return (
    <section className="party" aria-label={title}>
      <h2>{title}</h2>
      <div className="name">{p.name}</div>
      <dl>{rows.map(([k, v]) => [<dt key={k + 't'}>{k}</dt>, <dd key={k + 'd'} className="num">{v}</dd>])}</dl>
    </section>
  );
}

export default function InvoiceViewPage() {
  const { id = '' } = useParams();
  const [load, setLoad] = useState<Load>({ kind: 'loading' });
  const [xml, setXml] = useState<'idle' | 'busy' | 'error'>('idle');

  const fetchInvoice = useCallback(() => {
    setLoad({ kind: 'loading' });
    getInvoice(id)
      .then((inv) => setLoad({ kind: 'ready', inv }))
      .catch((e) => setLoad(e instanceof ApiError && (e.status === 404 || e.status === 400 || e.status === 422) ? { kind: 'notFound' } : { kind: 'error' }));
  }, [id]);

  useEffect(fetchInvoice, [fetchInvoice]);
  useEffect(() => {
    if (load.kind === 'ready') document.title = `Factura ${load.inv.number} · Facturare`;
  }, [load]);

  const back = <Link className="back" to="/facturi">← Facturi</Link>;

  if (load.kind === 'loading') {
    return (
      <div className="page" aria-busy="true">
        <span className="sr-only" role="status">Se încarcă factura…</span>
        <div className="sk-stack tight" aria-hidden="true"><span className="sk title" /><span className="sk row" /><span className="sk row" /><span className="sk block" /></div>
      </div>
    );
  }
  if (load.kind === 'notFound') {
    return (
      <div className="page">
        <div className="head">{back}<h1>Factura nu există</h1></div>
        <p>Adresa nu corespunde niciunei facturi. Căutați factura în <Link to="/facturi">lista facturilor</Link>.</p>
      </div>
    );
  }
  if (load.kind === 'error') {
    return (
      <div className="page">
        <div className="head">{back}</div>
        <div className="banner danger" role="alert">
          <ErrorIcon />
          <div>
            <p><strong>Factura nu s-a încărcat.</strong> Serverul nu a răspuns. Verificați conexiunea și încercați din nou.</p>
            <div className="actions"><button type="button" className="btn-secondary" onClick={fetchInvoice}>Încearcă din nou</button></div>
          </div>
        </div>
      </div>
    );
  }

  const inv = load.inv;
  function downloadXml() {
    setXml('busy');
    downloadFile(invoiceXmlPath(inv.id), `${inv.number}.xml`)
      .then(() => setXml('idle'))
      .catch(() => setXml('error'));
  }
  const cur = inv.currency === 'RON' ? 'Lei' : inv.currency;
  return (
    <div className="page">
      <div className="head">
        {back}
        <div className="titlerow"><h1>Factura <span className="num">{inv.number}</span></h1><span className="label-tag success">Emisă</span>
          <span className="spacer" />
          <button type="button" className="btn-secondary" disabled={xml === 'busy'} onClick={downloadXml}><DownloadIcon /> Descarcă XML</button>
        </div>
        {xml === 'error' && (
          <div className="banner danger" role="alert">
            <ErrorIcon />
            <div><p><strong>XML-ul nu s-a descărcat.</strong> Serverul nu a răspuns. Încercați din nou.</p></div>
          </div>
        )}
      </div>
      <div className="meta">
        <div><span>Data emiterii</span><strong className="num">{date(inv.issueDate)}</strong></div>
        <div><span>Termen de plată</span><strong className="num">{date(inv.dueDate)}</strong></div>
        <div><span>Monedă</span><strong>{inv.currency}</strong></div>
      </div>
      <div className="parties">
        <PartyBlock title="Furnizor" p={inv.supplier} />
        <PartyBlock title="Client" p={inv.client} />
      </div>
      <section aria-labelledby="h-lines">
        <h2 id="h-lines" className="section-h">Linii</h2>
        <table className="view">
          <thead>
            <tr>
              <th scope="col">Nr.</th><th scope="col">Produs / serviciu</th><th scope="col">U.M.</th><th scope="col" className="r">Cant.</th>
              <th scope="col" className="r">Preț unitar fără TVA ({cur})</th><th scope="col" className="r">Valoare ({cur})</th><th scope="col" className="r">TVA ({cur})</th>
            </tr>
          </thead>
          <tbody>
            {inv.lines.map((l) => (
              <tr key={l.position}>
                <td className="pos num">{l.position}</td>
                <td className="nm">{l.name}{l.discountPercent !== 0 && <div className="hint">Discount {l.discountPercent}%</div>}</td>
                <td data-label="U.M.">{l.unit}</td>
                <td className="r num" data-label="Cant.">{l.quantity}</td>
                <td className="r num" data-label="Preț unitar fără TVA">{price(l.unitPrice)}</td>
                <td className="r num" data-label="Valoare">{money(l.netAmount)}</td>
                <td className="r num" data-label="TVA">{money(l.vatAmount)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>
      <section aria-labelledby="h-tot">
        <div className="totals">
          <h2 id="h-tot" className="sr-only">Totaluri</h2>
          <div className="row"><span>Valoare fără TVA</span><span className="num">{money(inv.netTotal)}</span></div>
          {inv.vatSummary.map((v) => (
            <div className="row" key={v.vatRateCode}>
              <span>TVA {v.vatPercent}% <span className="muted num">(din {money(v.taxableAmount)})</span></span>
              <span className="num">{money(v.vatAmount)}</span>
            </div>
          ))}
          <div className="row grand"><span className="lbl">Total plată</span><span className="val num">{money(inv.total)} <span className="cur">{cur}</span></span></div>
        </div>
        {inv.legalNotes.length > 0 && (
          <div className="mentions muted" aria-label="Mențiuni legale">{inv.legalNotes.map((n) => <p key={n}>{n}</p>)}</div>
        )}
      </section>
      <p className="issued-by">Emisă de {inv.issuedBy}</p>
    </div>
  );
}
