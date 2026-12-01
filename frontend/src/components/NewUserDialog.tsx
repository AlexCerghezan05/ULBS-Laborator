import { useEffect, useRef, useState, type FormEvent } from 'react';
import { ApiError, createUser, type Role, type User } from '../api';
import { ErrorIcon } from '../icons';
import { checkNewUser, ROLE_LABEL, ROLES, USERNAME_TAKEN, type Errors, type NewUserForm } from '../users';

// „Cont nou” (mocks/DS-p21-users.html, stările „Dialog: cont nou”): doar Admin (D-066). Parola
// inițială de două ori, regula D-067; serverul păstrează doar hash-ul. POST /api/users (C-001).

type Props = { open: boolean; onClose: () => void; onCreated: (u: User) => void };
type Key = keyof NewUserForm;

const EMPTY: NewUserForm = { fullName: '', username: '', role: 'OPERATOR', password: '', confirm: '' };
const ORDER: Key[] = ['fullName', 'username', 'role', 'password', 'confirm'];
const SERVER_FIELD: Record<string, Key> = { fullName: 'fullName', username: 'username', role: 'role', password: 'password' };

export default function NewUserDialog({ open, onClose, onCreated }: Props) {
  const ref = useRef<HTMLDialogElement>(null);
  const [v, setV] = useState<NewUserForm>(EMPTY);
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
    if (first) ref.current?.querySelector<HTMLElement>(`#nu-${first}`)?.focus();
  }

  async function submit(ev: FormEvent) {
    ev.preventDefault();
    const e = checkNewUser(v);
    setErrors(e);
    setFailure(null);
    if (Object.keys(e).length) {
      focusFirst(e);
      return;
    }
    setBusy(true);
    try {
      const created = await createUser({ username: v.username, fullName: v.fullName.trim(), role: v.role, password: v.password });
      setV(EMPTY);
      onCreated(created);
    } catch (err) {
      const field = err instanceof ApiError && err.code === 'VALIDATION' ? SERVER_FIELD[err.detail?.field ?? ''] : undefined;
      if (err instanceof ApiError && err.code === 'USERNAME_TAKEN') {
        const next = { username: USERNAME_TAKEN(v.username) };
        setErrors(next);
        focusFirst(next);
      } else if (field) {
        const next = { [field]: 'Valoarea nu e acceptată. Verificați câmpul.' };
        setErrors(next);
        focusFirst(next);
      } else {
        setFailure(err instanceof ApiError && err.status === 403
          ? 'Contul dumneavoastră nu poate crea utilizatori.'
          : 'Contul nu a fost creat: serverul nu a răspuns. Încercați din nou.');
      }
    } finally {
      setBusy(false);
    }
  }

  function field(key: Exclude<Key, 'role'>, label: string, opts: { type?: string; hint?: string; autoComplete?: string } = {}) {
    const err = errors[key];
    return (
      <div className="field">
        <label htmlFor={`nu-${key}`}>{label}</label>
        <input id={`nu-${key}`} type={opts.type ?? 'text'} className={`input${err ? ' has-error' : ''}`}
          autoComplete={opts.autoComplete ?? 'off'} autoCapitalize="none" spellCheck={false}
          value={v[key]} disabled={busy} onChange={(e) => setV({ ...v, [key]: e.target.value })}
          aria-invalid={err ? true : undefined} aria-describedby={err ? `nu-${key}-err` : opts.hint ? `nu-${key}-hint` : undefined} />
        {err ? <div className="err" id={`nu-${key}-err`}><ErrorIcon size={16} /><span>{err}</span></div>
          : opts.hint && <div className="hint" id={`nu-${key}-hint`}>{opts.hint}</div>}
      </div>
    );
  }

  return (
    <dialog ref={ref} className="dialog" aria-labelledby="nu-h" onClose={onClose}>
      <form onSubmit={submit} noValidate>
        <h2 id="nu-h">Cont nou</h2>
        {failure && <div className="banner danger" role="alert"><ErrorIcon /><p>{failure}</p></div>}
        {field('fullName', 'Nume afișat')}
        {field('username', 'Nume de utilizator', { hint: 'Litere, cifre, „.”, „_” sau „-”, fără spații.' })}
        <fieldset className="radios" id="nu-role">
          <legend>Rol</legend>
          {ROLES.map((r: Role) => (
            <label key={r}><input type="radio" name="nu-role" checked={v.role === r} disabled={busy}
              onChange={() => setV({ ...v, role: r })} /> {ROLE_LABEL[r]}</label>
          ))}
          {errors.role && <div className="err"><ErrorIcon size={16} /><span>{errors.role}</span></div>}
        </fieldset>
        {field('password', 'Parola inițială', { type: 'password', hint: 'Cel puțin 12 caractere.', autoComplete: 'new-password' })}
        {field('confirm', 'Confirmați parola', { type: 'password', autoComplete: 'new-password' })}
        <div className="row">
          <button type="button" className="btn-secondary" onClick={onClose} disabled={busy}>Renunțați</button>
          <button type="submit" className="btn btn-inline" disabled={busy} aria-busy={busy || undefined}>
            {busy ? 'Se creează…' : 'Creați contul'}
          </button>
        </div>
      </form>
    </dialog>
  );
}
