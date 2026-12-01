import { useEffect, useRef, useState } from 'react';
import { ApiError, sendReminder } from '../api';
import { ErrorIcon, FileIcon, MailIcon } from '../icons';
import { reminderError, type ReminderReason, type ReminderRow } from '../reminders';

// Confirmarea „Trimiteți reminder-ul?” din DS-p21-invoice-view (starea „Reminder: confirmare”):
// destinatarul, subiectul, atașamentul și textul exact al emailului; emailul nu se poate retrage.

type Props = {
  open: boolean; invoiceId: number; number: string; recipient: string; subject: string; body: string;
  onClose: () => void;
  onSent: (row: ReminderRow) => void;
  /** Refuzul serverului (409) sau eroarea SMTP (502): pagina reîncarcă starea și arată bannerul. */
  onRefused: (r: { reason: ReminderReason } | { failure: string }) => void;
};

export default function ReminderDialog({ open, invoiceId, number, recipient, subject, body, onClose, onSent, onRefused }: Props) {
  const ref = useRef<HTMLDialogElement>(null);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);

  useEffect(() => {
    const d = ref.current;
    if (!d) return;
    if (open && !d.open) {
      setFailure(null);
      d.showModal();
    }
    if (!open && d.open) d.close();
  }, [open]);

  async function send() {
    setBusy(true);
    setFailure(null);
    try {
      onSent(await sendReminder(invoiceId));
    } catch (e) {
      const r = reminderError(e);
      // Fără răspuns de la server: rămânem în dialog. Un răspuns (409, 502) schimbă starea paginii.
      if (e instanceof ApiError) onRefused(r);
      else if ('failure' in r) setFailure(r.failure);
    } finally {
      setBusy(false);
    }
  }

  return (
    <dialog ref={ref} className="dialog" aria-labelledby="rem-h" onClose={onClose}>
      <div className="dialog-body">
        <h2 id="rem-h">Trimiteți reminder-ul?</h2>
        <dl className="mail">
          <dt>Către</dt><dd className="num">{recipient}</dd>
          <dt>Subiect</dt><dd>{subject}</dd>
          <dt>Atașament</dt><dd className="num"><FileIcon /> {number}.pdf</dd>
        </dl>
        <p className="mail-body">{body}</p>
        <p className="hint">Emailul pleacă imediat și nu se poate retrage. Apare în jurnalul „Reminder-e”.</p>
        {failure && <div className="banner danger" role="alert"><ErrorIcon /><p><strong>Reminder-ul nu s-a trimis.</strong> {failure}</p></div>}
        <div className="row">
          <button type="button" className="btn-secondary" onClick={onClose} disabled={busy}>Anulează</button>
          <button type="button" className="btn btn-inline" onClick={send} disabled={busy} aria-busy={busy || undefined}>
            <MailIcon /> {busy ? 'Se trimite…' : 'Trimite'}
          </button>
        </div>
      </div>
    </dialog>
  );
}
