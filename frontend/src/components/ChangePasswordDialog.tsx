import { useEffect, useRef, useState, type FormEvent } from 'react';
import { ApiError, changeOwnPassword } from '../api';
import { ErrorIcon } from '../icons';
import { checkPasswordChange, type Errors, type PasswordChangeForm } from '../users';

// „Parola mea” (mocks/DS-p21-users.html, stările „Dialog: parola mea”): orice rol își schimbă parola
// cu parola actuală (D-066); cea nouă respectă D-067. POST /api/me/password (C-001).

type Props = { open: boolean; onClose: () => void; onChanged: () => void };
type Key = keyof PasswordChangeForm;

const EMPTY: PasswordChangeForm = { current: '', next: '', confirm: '' };
const ORDER: Key[] = ['current', 'next', 'confirm'];

export default function ChangePasswordDialog({ open, onClose, onChanged }: Props) {
  const ref = useRef<HTMLDialogElement>(null);
  const [v, setV] = useState<PasswordChangeForm>(EMPTY);
  const [errors, setErrors] = useState<Errors<Key>>({});
  const [failure, setFailure] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    const d = ref.current;
    if (!d) return;
    if (open && !d.open) {
      setV(EMPTY);
      setErrors({});
      setFailure(null);
      d.showModal();
    }
    if (!open && d.open) d.close();
  }, [open]);

  function focusFirst(e: Errors<Key>) {
    const first = ORDER.find((k) => e[k]);
    if (first) ref.current?.querySelector<HTMLElement>(`#pw-${first}`)?.focus();
  }

  async function submit(ev: FormEvent) {
    ev.preventDefault();
    const e = checkPasswordChange(v);
    setErrors(e);
    setFailure(null);
    if (Object.keys(e).length) {
      focusFirst(e);
      return;
    }
    setBusy(true);
    try {
      await changeOwnPassword(v.current, v.next);
      setV(EMPTY);
      onChanged();
    } catch (err) {
      const field = err instanceof ApiError ? err.detail?.field : undefined;
      if (err instanceof ApiError && err.code === 'WRONG_PASSWORD') {
        const next = { current: 'Parola actuală nu este corectă.' };
        setErrors(next);
        setV({ ...v, current: '' });
        focusFirst(next);
      } else if (field === 'newPassword') {
        const next = { next: 'Parola nouă nu respectă regula: cel puțin 12 caractere.' };
        setErrors(next);
        focusFirst(next);
      } else {
        setFailure('Parola nu s-a schimbat: serverul nu a răspuns. Încercați din nou.');
      }
    } finally {
      setBusy(false);
    }
  }

  function field(key: Key, label: string, autoComplete: string, hint?: string) {
    const err = errors[key];
    return (
      <div className="field">
        <label htmlFor={`pw-${key}`}>{label}</label>
        <input id={`pw-${key}`} type="password" className={`input${err ? ' has-error' : ''}`} autoComplete={autoComplete}
          value={v[key]} disabled={busy} onChange={(e) => setV({ ...v, [key]: e.target.value })}
          aria-invalid={err ? true : undefined} aria-describedby={err ? `pw-${key}-err` : hint ? `pw-${key}-hint` : undefined} />
        {err ? <div className="err" id={`pw-${key}-err`}><ErrorIcon size={16} /><span>{err}</span></div>
          : hint && <div className="hint" id={`pw-${key}-hint`}>{hint}</div>}
      </div>
    );
  }

  return (
    <dialog ref={ref} className="dialog" aria-labelledby="pw-h" onClose={onClose}>
      <form onSubmit={submit} noValidate>
        <h2 id="pw-h">Parola mea</h2>
        {failure && <div className="banner danger" role="alert"><ErrorIcon /><p>{failure}</p></div>}
        {field('current', 'Parola actuală', 'current-password')}
        {field('next', 'Parola nouă', 'new-password', 'Cel puțin 12 caractere.')}
        {field('confirm', 'Confirmați parola nouă', 'new-password')}
        <div className="row">
          <button type="button" className="btn-secondary" onClick={onClose} disabled={busy}>Renunțați</button>
          <button type="submit" className="btn btn-inline" disabled={busy} aria-busy={busy || undefined}>
            {busy ? 'Se salvează…' : 'Schimbați parola'}
          </button>
        </div>
      </form>
    </dialog>
  );
}
