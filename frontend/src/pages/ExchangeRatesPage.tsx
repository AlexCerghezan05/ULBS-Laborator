import { useCallback, useEffect, useState } from 'react';
import { ApiError, getExchangeRates, importExchangeRates, type ExchangeRates } from '../api';
import { useMe } from '../components/AppShell';
import { importBand } from '../exchangeRates';
import { date, rate } from '../format';
import { CheckCircleIcon, DownloadIcon, ErrorIcon } from '../icons';

// DS-p21-exchange-rates (mocks/DS-p21-exchange-rates.html): cursurile BNR EUR și USD din ultimele 30
// de zile cu curs, cele mai noi primele, și banda cu ultima încercare de import. Toate rolurile citesc
// (D-012); „Importă acum” doar pentru Admin (C-002).

type Load = { kind: 'loading' } | { kind: 'error' } | { kind: 'ready'; data: ExchangeRates };

export default function ExchangeRatesPage() {
  const me = useMe();
  const admin = me?.role === 'ADMIN';
  const [load, setLoad] = useState<Load>({ kind: 'loading' });
  const [busy, setBusy] = useState(false);
  const [justImported, setJustImported] = useState(false);
  const [importError, setImportError] = useState(false);

  const fetchRates = useCallback((quiet = false) => {
    if (!quiet) setLoad({ kind: 'loading' });
    return getExchangeRates().then((data) => setLoad({ kind: 'ready', data })).catch(() => setLoad({ kind: 'error' }));
  }, []);
  useEffect(() => { fetchRates(); }, [fetchRates]);

  async function importNow() {
    setBusy(true);
    setImportError(false);
    try {
      await importExchangeRates();
      setJustImported(true);
    } catch (e) {
      // 502 BNR_UNAVAILABLE: încercarea eșuată e în lastImport și apare în bandă.
      setJustImported(false);
      if (!(e instanceof ApiError && e.code === 'BNR_UNAVAILABLE')) setImportError(true);
    }
    await fetchRates(true);
    setBusy(false);
  }

  const ready = load.kind === 'ready';
  const head = (
    <div className="head">
      <div className="titlerow"><h1>Cursuri BNR</h1><span className="spacer" />
        {admin && ready && (
          <button type="button" className="btn btn-inline" disabled={busy} aria-busy={busy || undefined} onClick={importNow}>
            {busy ? 'Se importă…' : <><DownloadIcon /> Importă acum</>}
          </button>
        )}
      </div>
      <p className="muted">Cursul de referință BNR, în lei. Facturile în EUR și USD folosesc cursul din ziua bancară precedentă emiterii.</p>
    </div>
  );

  let body;
  if (load.kind === 'loading') {
    body = (
      <div aria-busy="true">
        <span className="sr-only" role="status">Se încarcă cursurile…</span>
        <div className="sk-stack tight" aria-hidden="true">{Array.from({ length: 5 }, (_, i) => <span key={i} className="sk row" />)}</div>
      </div>
    );
  } else if (load.kind === 'error') {
    body = (
      <div className="banner danger" role="alert">
        <ErrorIcon />
        <div>
          <p><strong>Cursurile nu s-au încărcat.</strong> Serverul nu a răspuns. Verificați conexiunea și încercați din nou.</p>
          <div className="actions"><button type="button" className="btn-secondary" onClick={() => fetchRates()}>Încearcă din nou</button></div>
        </div>
      </div>
    );
  } else {
    const { rates, lastImport } = load.data;
    const band = importBand(lastImport, justImported);
    body = (
      <>
        {importError && (
          <div className="banner danger" role="alert">
            <ErrorIcon />
            <div><p><strong>Importul nu a pornit.</strong> Serverul nu a răspuns. Încercați din nou.</p></div>
          </div>
        )}
        {rates.length === 0 ? (
          <section className="empty dashed" aria-labelledby="empty-h">
            <h2 id="empty-h">Niciun curs importat încă</h2>
            <p className="muted">Cursurile BNR se importă automat în zilele lucrătoare, după ora 13:00.{admin && ' Le puteți importa acum cu „Importă acum”.'}</p>
          </section>
        ) : (
          <>
            {band && (
              <div className={`banner ${band.tone}`} role="status">
                {band.tone === 'success' ? <CheckCircleIcon /> : <ErrorIcon />}
                <div><h2>{band.title}</h2><div className="sm">{band.text}</div></div>
              </div>
            )}
            <table className="list rates">
              <caption className="sr-only">Cursuri BNR, lei pentru o unitate</caption>
              <thead><tr><th scope="col">Data</th><th scope="col" className="r">1 EUR</th><th scope="col" className="r">1 USD</th></tr></thead>
              <tbody>
                {rates.map((r) => (
                  <tr key={r.date}>
                    <td className="num dt">{date(r.date)}</td>
                    <td className="r num d" data-label="1 EUR:">{r.EUR === null ? '—' : `${rate(r.EUR)} Lei`}</td>
                    <td className="r num d" data-label="1 USD:">{r.USD === null ? '—' : `${rate(r.USD)} Lei`}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </>
        )}
      </>
    );
  }

  return <div className="page">{head}{body}</div>;
}
