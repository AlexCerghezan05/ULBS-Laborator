// Reminder-ele de plată pe pagina facturii (DS-p21-invoice-view, D-022, D-072): de ce „Trimite
// reminder” e dezactivat, textele bannerelor și ale jurnalului. Serverul verifică din nou tot (C-002).
import { ApiError } from './api';

export type ReminderReason = 'EMAIL_NOT_CONFIGURED' | 'NO_CLIENT_EMAIL' | 'NOT_PAYABLE' | 'ALREADY_SENT_TODAY';
export type ReminderRow = {
  id: number; sentAt: string; recipient: string; kind: 'MANUAL' | 'AUTO'; sentBy: string | null;
  status: 'OK' | 'ERROR'; error: string | null;
};
export type ReminderState = {
  emailConfigured: boolean; clientId: number; recipient: string | null; canSend: boolean;
  reason: ReminderReason | null; log: ReminderRow[];
};

/** Motivul afișat sub butonul dezactivat, ca în machetă; NO_CLIENT_EMAIL are și legătura spre client. */
export const REMINDER_REASON: Record<ReminderReason, string> = {
  EMAIL_NOT_CONFIGURED: 'Emailul nu este configurat. Cereți administratorului să completeze setările SMTP pe server.',
  NOT_PAYABLE: 'Factura este plătită; nu se trimite reminder.',
  NO_CLIENT_EMAIL: 'Clientul nu are email.',
  ALREADY_SENT_TODAY: 'Azi s-a trimis deja un reminder pentru această factură.',
};

export const REMINDER_MSG = {
  sendFailed: 'Serverul de email nu a răspuns. Încercarea apare în jurnal; puteți încerca din nou.',
  server: 'Serverul nu a răspuns. Încercați din nou.',
};

/** Eroarea unei trimiteri: un motiv cunoscut (409) sau un mesaj pentru bannerul roșu. */
export function reminderError(e: unknown): { reason: ReminderReason } | { failure: string } {
  if (e instanceof ApiError && e.status === 409 && e.code && e.code in REMINDER_REASON) {
    return { reason: e.code as ReminderReason };
  }
  if (e instanceof ApiError && e.code === 'EMAIL_SEND_FAILED') return { failure: REMINDER_MSG.sendFailed };
  return { failure: REMINDER_MSG.server };
}

/** „2026-12-01T10:42:05+02:00” → „01.12.2026 10:42”, în ora României. */
export function sentAt(iso: string): string {
  const parts = new Intl.DateTimeFormat('ro-RO', {
    timeZone: 'Europe/Bucharest', day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false,
  }).formatToParts(new Date(iso));
  const p = (t: string) => parts.find((x) => x.type === t)?.value ?? '';
  return `${p('day')}.${p('month')}.${p('year')} ${p('hour')}:${p('minute')}`;
}

/** „Manual · Ion Ionescu” sau „Automat”. */
export function sentBy(r: ReminderRow): string {
  return r.kind === 'AUTO' ? 'Automat' : `Manual · ${r.sentBy ?? '—'}`;
}

/** Subiectul și textul emailului, pentru confirmare; identice cu ReminderEmail de pe server. */
export function emailPreview(v: { number: string; issueDate: string; dueDate: string; remaining: number; currency: string; supplier: string },
  fmtDate: (iso: string) => string, money: (n: number) => string): { subject: string; body: string } {
  const amount = `${money(v.remaining)} ${v.currency === 'RON' ? 'Lei' : v.currency}`;
  return {
    subject: `Reminder de plată: factura ${v.number} din ${fmtDate(v.issueDate)}`,
    body: `Bună ziua,\n\nVă reamintim că factura ${v.number} din ${fmtDate(v.issueDate)}, cu termenul de plată ${fmtDate(v.dueDate)}, `
      + `are un rest de plată de ${amount}.\n\nGăsiți factura atașată. Dacă ați plătit deja, vă rugăm să ignorați acest mesaj.\n\n`
      + `Cu stimă,\n${v.supplier}\n`,
  };
}
