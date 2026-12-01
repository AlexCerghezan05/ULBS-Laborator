import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router';
import { ApiError, downloadFile, getInvoice, getReminders, type InvoiceView, type Party, type PaymentMethod } from '../api';
import { canWrite, useMe } from '../components/AppShell';
import PaymentDialog from '../components/PaymentDialog';
import ReminderDialog from '../components/ReminderDialog';
import { countyName } from '../counties';
import { date, money, price, rate, todayIso } from '../format';
import { DownloadIcon, ErrorIcon, CheckCircleIcon, MailIcon, WarnIcon } from '../icons';
import { REMINDER_REASON, emailPreview, sentAt, sentBy, type ReminderReason, type ReminderState } from '../reminders';
import { STATUS } from '../status';
import { invoicePdfPath, invoiceXmlPath } from '../xmlExport';

// DS-p21-invoice-view (mocks/DS-p21-invoice-view.html), varianta simplă: factura emisă, read-only,
// în ordinea SmartBill; datele sunt copia de la emitere (D-027). „Descarcă XML” (D-009) pentru toate
// rolurile (D-012). Statusul, „Stornează” (DS-p21-storno-form) și „Înregistrează încasare”
// (dialogul din DS-p21-payments) pentru Admin și Operator; încasările, restul de plată și
// storno-urile sub totaluri; pe un storno, legătura spre factura originală (D-059). La EUR/USD: cursul
// BNR folosit și „Echivalent în Lei” (D-008, D-062). „Descarcă PDF” (D-063) pentru toate rolurile.
// Reminder-e (D-022, D-072): „Trimite reminder” (Admin, Operator) cu confirmare, motivul când e
// dezactivat și jurnalul, pentru toate rolurile.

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
  const [pdf, setPdf] = useState<'idle' | 'busy' | 'error'>('idle');
  const me = useMe();
  const [paying, setPaying] = useState(false);
  const [saved, setSaved] = useState<{ amount: number; method: PaymentMethod; receiptNumber: string | null } | null>(null);

  const fetchInvoice = useCallback(() => {
    setLoad({ kind: 'loading' });
    getInvoice(id)
      .then((inv) => setLoad({ kind: 'ready', inv }))
      .catch((e) => setLoad(e instanceof ApiError && (e.status === 404 || e.status === 400 || e.status === 422) ? { kind: 'notFound' } : { kind: 'error' }));
  }, [id]);

  useEffect(fetchInvoice, [fetchInvoice]);
  const [rem, setRem] = useState<ReminderState | 'error' | null>(null);
  const [reminding, setReminding] = useState(false);
  const [remBanner, setRemBanner] = useState<{ sentTo: string } | { failure: string } | null>(null);
  const fetchReminders = useCallback(() => {
    getReminders(Number(id)).then(setRem).catch(() => setRem('error'));
  }, [id]);
  useEffect(() => { if (load.kind === 'ready') fetchReminders(); }, [load, fetchReminders]);
  useEffect(() => {
    if (load.kind === 'ready') document.title = `${load.inv.docType === 'STORNO' ? 'Storno' : 'Factura'} ${load.inv.number} · Facturare`;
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
  function downloadPdf() {
    setPdf('busy');
    downloadFile(invoicePdfPath(inv.id), `${inv.number}.pdf`)
      .then(() => setPdf('idle'))
      .catch(() => setPdf('error'));
  }
  const cur = inv.currency === 'RON' ? 'Lei' : inv.currency;
  const storno = inv.docType === 'STORNO';
  const writer = canWrite(me);
  const canPay = writer && !storno && inv.remaining !== null && inv.remaining > 0;
  const status = STATUS[inv.status];
  const today = todayIso();
  const remState = rem !== null && rem !== 'error' ? rem : null;
  const showRemind = writer && !storno;
  const remReason: ReminderReason | null = remState?.reason ?? null;
  const preview = emailPreview({ number: inv.number, issueDate: inv.issueDate, dueDate: inv.dueDate, remaining: inv.remaining ?? 0,
    currency: inv.currency, supplier: inv.supplier.name }, date, money);
  return (
    <div className="page">
      <div className="head">
        {back}
        <div className="titlerow"><h1>{storno ? 'Storno' : 'Factura'} <span className="num">{inv.number}</span></h1>
          <span className={`label-tag ${status.tone}`}>{status.label}</span>
          <span className="spacer" />
          <button type="button" className="btn-secondary" disabled={pdf === 'busy'} onClick={downloadPdf}><DownloadIcon /> Descarcă PDF</button>
          <button type="button" className="btn-secondary" disabled={xml === 'busy'} onClick={downloadXml}><DownloadIcon /> Descarcă XML</button>
          {writer && inv.stornoAllowed && <Link className="btn-secondary" to={`/facturi/${inv.id}/storno`}>Stornează</Link>}
          {showRemind && (
            <button type="button" className="btn-secondary" disabled={!remState?.canSend}
              aria-describedby={remReason ? 'rem-why' : undefined} onClick={() => { setRemBanner(null); setReminding(true); }}>
              <MailIcon /> Trimite reminder
            </button>
          )}
          {canPay && <button type="button" className="btn btn-inline" onClick={() => { setSaved(null); setPaying(true); }}>Înregistrează încasare</button>}
        </div>
        {showRemind && remReason && (
          <p className="hint rem-why" id="rem-why">{REMINDER_REASON[remReason]}
            {remReason === 'NO_CLIENT_EMAIL' && remState && <> <Link to={`/clienti/${remState.clientId}`}>Adăugați emailul în fișa clientului</Link>.</>}
          </p>
        )}
        {remBanner && 'sentTo' in remBanner && (
          <div className="banner success" role="status">
            <CheckCircleIcon />
            <div><p><strong>Reminder trimis.</strong> Emailul a plecat la <span className="num">{remBanner.sentTo}</span>, cu factura atașată.</p></div>
          </div>
        )}
        {remBanner && 'failure' in remBanner && (
          <div className="banner danger" role="alert">
            <ErrorIcon />
            <div><p><strong>Reminder-ul nu s-a trimis.</strong> {remBanner.failure}</p></div>
          </div>
        )}
        {inv.originalInvoice && (
          <p className="sm client-line">Stornează factura <Link className="num" to={`/facturi/${inv.originalInvoice.id}`}>{inv.originalInvoice.number}</Link></p>
        )}
        {saved && (
          <div className="banner success" role="status">
            <CheckCircleIcon />
            <div><p><strong>Încasare înregistrată.</strong> {money(saved.amount)} {cur}, {saved.method === 'NUMERAR' ? 'numerar' : 'transfer bancar'}.
              {saved.receiptNumber && <> Chitanța <span className="num">{saved.receiptNumber}</span>.</>}
              {inv.status === 'PLATITA' && ' Factura e plătită.'}</p></div>
          </div>
        )}
        {pdf === 'error' && (
          <div className="banner danger" role="alert">
            <ErrorIcon />
            <div><p><strong>PDF-ul nu s-a descărcat.</strong> Serverul nu a răspuns. Încercați din nou.</p></div>
          </div>
        )}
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
        {inv.exchangeRate && (
          <div><span>Curs BNR din <span className="num">{date(inv.exchangeRate.rateDate)}</span></span>
            <strong className="num">1 {inv.currency} = {rate(inv.exchangeRate.rate)} Lei</strong>
            {inv.exchangeRate.fallback && <span className="label-tag warning"><WarnIcon size={12} /> Curs de rezervă</span>}</div>
        )}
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
          {inv.exchangeRate && (
            <>
              <h3 className="sm muted equiv-h">Echivalent în Lei</h3>
              <div className="row"><span>Valoare fără TVA</span><span className="num">{money(inv.netTotalRon)} Lei</span></div>
              <div className="row"><span>TVA</span><span className="num">{money(inv.vatTotalRon)} Lei</span></div>
              <div className="row"><span>Total</span><span className="num">{money(inv.totalRon)} Lei</span></div>
            </>
          )}
        </div>
        {inv.legalNotes.length > 0 && (
          <div className="mentions muted" aria-label="Mențiuni legale">{inv.legalNotes.map((n) => <p key={n}>{n}</p>)}</div>
        )}
      </section>
      {!storno && (
        <section aria-labelledby="h-pay">
          <h2 id="h-pay" className="section-h">Încasări</h2>
          {inv.payments.length > 0 ? (
            <table className="view">
              <thead><tr><th scope="col">Data</th><th scope="col">Mod</th><th scope="col">Chitanță</th><th scope="col" className="r">Sumă ({cur})</th></tr></thead>
              <tbody>
                {inv.payments.map((p) => (
                  <tr key={p.id}>
                    <td className="num" data-label="Data">{date(p.paidOn)}</td>
                    <td data-label="Mod">{p.method === 'NUMERAR' ? 'Numerar' : 'Transfer'}</td>
                    <td className="num" data-label="Chitanță">{p.receiptNumber ?? '—'}</td>
                    <td className="r num" data-label="Sumă">{money(p.amount)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          ) : <p className="muted">Nicio încasare înregistrată.</p>}
          <div className="rest"><span>{(inv.remaining ?? 0) < 0 ? 'De restituit' : 'Rest de plată'}</span>
            <span className="num">{money(Math.abs(inv.remaining ?? 0))} {cur}</span></div>
        </section>
      )}
      {!storno && (
        <section aria-labelledby="h-rem">
          <h2 id="h-rem" className="section-h">Reminder-e</h2>
          {rem === null && <p className="muted" role="status">Se încarcă jurnalul…</p>}
          {rem === 'error' && (
            <p className="muted">Jurnalul nu s-a încărcat. <button type="button" className="btn-quiet" onClick={fetchReminders}>Încearcă din nou</button></p>
          )}
          {remState && (remState.log.length > 0 ? (
            <table className="view">
              <thead><tr><th scope="col">Data și ora</th><th scope="col">Către</th><th scope="col">Trimis</th><th scope="col">Rezultat</th></tr></thead>
              <tbody>
                {remState.log.map((r) => (
                  <tr key={r.id}>
                    <td className="num" data-label="Data și ora">{sentAt(r.sentAt)}</td>
                    <td className="nm num" data-label="Către">{r.recipient}</td>
                    <td data-label="Trimis">{sentBy(r)}</td>
                    <td data-label="Rezultat">{r.status === 'OK'
                      ? <span className="label-tag success">Trimis</span>
                      : <><span className="label-tag danger">Eroare</span>{r.error && <div className="hint">{r.error}</div>}</>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          ) : <p className="muted">Niciun reminder trimis.</p>)}
        </section>
      )}
      {inv.stornos.length > 0 && (
        <section aria-labelledby="h-st">
          <h2 id="h-st" className="section-h">Storno-uri</h2>
          <ul className="links">
            {inv.stornos.map((s) => (
              <li key={s.id}><Link className="num" to={`/facturi/${s.id}`}>{s.number}</Link> <span className="muted num">· {date(s.issueDate)} · {money(s.total)} {cur}</span></li>
            ))}
          </ul>
        </section>
      )}
      <p className="issued-by">Emisă de {inv.issuedBy}</p>
      {canPay && (
        <PaymentDialog open={paying} invoiceId={inv.id} number={inv.number} total={inv.total}
          ctx={{ remaining: inv.remaining ?? 0, issueDate: inv.issueDate, today }}
          onClose={() => setPaying(false)}
          onSaved={(r) => { setPaying(false); setSaved(r); getInvoice(id).then((next) => setLoad({ kind: 'ready', inv: next })).catch(() => setLoad({ kind: 'error' })); }} />
      )}
      {showRemind && remState?.canSend && remState.recipient && (
        <ReminderDialog open={reminding} invoiceId={inv.id} number={inv.number} recipient={remState.recipient}
          subject={preview.subject} body={preview.body}
          onClose={() => setReminding(false)}
          onSent={(row) => { setReminding(false); setRemBanner({ sentTo: row.recipient }); fetchReminders(); }}
          onRefused={(r) => { setReminding(false); setRemBanner('failure' in r ? r : null); fetchReminders(); }} />
      )}
    </div>
  );
}
