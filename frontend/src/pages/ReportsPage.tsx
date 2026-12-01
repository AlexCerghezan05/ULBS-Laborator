import { useState } from 'react';
import { downloadFile } from '../api';
import { useMe } from '../components/AppShell';
import { todayIso } from '../format';
import { DownloadIcon, ErrorIcon } from '../icons';
import { canSeeReports, defaultPeriod, reportFileName, reportPath, validatePeriod, type PeriodError, type ReportKind } from '../reports';

// DS-p21-reports (mocks/DS-p21-reports.html): perioada și cele două rapoarte CSV, jurnalul de vânzări
// și încasările (C-002, D-064), plus amândouă într-un fișier XLSX (D-073). Doar Admin și Contabil (D-012); Operatorul vede banda „Nu aveți acces”.

const REPORTS: { kind: ReportKind; title: string; text: string }[] = [
  {
    kind: 'sales-journal',
    title: 'Jurnal de vânzări',
    text: 'Facturile și storno-urile emise, pe serii (inclusiv Bolt): client, CUI/CNP, baza și TVA-ul pe cote, totalul, moneda și echivalentul în Lei, statusul.',
  },
  { kind: 'payments', title: 'Încasări', text: 'Încasările din perioadă: data, chitanța, factura, clientul, suma și moneda.' },
  {
    kind: 'xlsx',
    title: 'Excel (XLSX)',
    text: 'Ambele rapoarte într-un singur fișier, câte o foaie fiecare: „Jurnal de vânzări” și „Încasări”, cu totalurile calculate de Excel.',
  },
];

export default function ReportsPage() {
  const me = useMe();
  const [period, setPeriod] = useState(() => defaultPeriod(todayIso()));
  const [fieldError, setFieldError] = useState<PeriodError | null>(null);
  const [busy, setBusy] = useState<ReportKind | null>(null);
  const [failed, setFailed] = useState(false);

  const head = (
    <div className="head">
      <div className="titlerow"><h1>Rapoarte</h1></div>
      <p className="muted">Fișiere CSV pentru Excel sau un singur fișier Excel (XLSX). Jurnalul ia facturile după data emiterii; încasările, după data încasării.</p>
    </div>
  );

  if (!canSeeReports(me?.role)) {
    return (
      <div className="page">
        {head}
        <div className="banner danger" role="alert">
          <ErrorIcon />
          <div><h2>Nu aveți acces la rapoarte</h2><div className="sm">Rapoartele sunt pentru Admin și Contabil.</div></div>
        </div>
      </div>
    );
  }

  function download(kind: ReportKind) {
    const error = validatePeriod(period);
    setFieldError(error);
    setFailed(false);
    if (error) {
      document.getElementById(`r-${error.field}`)?.focus();
      return;
    }
    setBusy(kind);
    downloadFile(reportPath(kind, period), reportFileName(kind, period))
      .catch(() => setFailed(true))
      .finally(() => setBusy(null));
  }

  function dateField(field: 'from' | 'to', label: string) {
    const err = fieldError?.field === field ? fieldError.message : null;
    return (
      <div className="field">
        <label htmlFor={`r-${field}`}>{label}</label>
        <input id={`r-${field}`} type="date" className={`input num${err ? ' has-error' : ''}`} value={period[field]}
          aria-invalid={err ? true : undefined} aria-describedby={err ? `r-${field}-err` : undefined}
          onChange={(e) => setPeriod({ ...period, [field]: e.target.value })} />
        {err && <div className="err" id={`r-${field}-err`}><ErrorIcon size={16} /><span>{err}</span></div>}
      </div>
    );
  }

  return (
    <div className="page">
      {head}
      {failed && (
        <div className="banner danger" role="alert">
          <ErrorIcon />
          <div><h2>Raportul nu s-a descărcat</h2><div className="sm">Serverul nu a răspuns. Încercați din nou.</div></div>
        </div>
      )}
      <div className="form-row top">
        {dateField('from', 'De la')}
        {dateField('to', 'Până la')}
      </div>
      <div className="reports">
        {REPORTS.map((r) => (
          <div className="report" key={r.kind}>
            <div><h2>{r.title}</h2><p className="muted sm">{r.text}</p></div>
            <button type="button" className={r.kind === 'sales-journal' ? 'btn btn-inline' : 'btn-secondary'}
              disabled={busy === r.kind} aria-busy={busy === r.kind || undefined} onClick={() => download(r.kind)}>
              {busy === r.kind ? 'Se descarcă…' : <><DownloadIcon /> {r.kind === 'xlsx' ? 'Descarcă Excel (XLSX)' : 'Descarcă CSV'}</>}
            </button>
          </div>
        ))}
      </div>
    </div>
  );
}
