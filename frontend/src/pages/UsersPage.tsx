import { useCallback, useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { ApiError, changeUserRole, listUsers, userAction, type Role, type User, type UserAction } from '../api';
import { useMe } from '../components/AppShell';
import NewUserDialog from '../components/NewUserDialog';
import { dateTime } from '../format';
import { CheckCircleIcon, ErrorIcon, PlusIcon, SmallLockIcon } from '../icons';
import { canManageUsers, ROLE_LABEL, ROLES, userStatus } from '../users';

// DS-p21-users (mocks/DS-p21-users.html): conturile aplicației, doar pentru Admin (D-066, D-012).
// Contul nou, rolul (D-042), dezactivarea cu confirmare (D-041), reactivarea, deblocarea (D-065).
// Ultimul Admin și contul propriu le verifică serverul (409 LAST_ADMIN, SELF_CHANGE; C-001).

type Load = { kind: 'loading' } | { kind: 'error' } | { kind: 'ready'; users: User[] };
type Notice = { kind: 'success' | 'danger'; title: string; text: string } | null;

function errorNotice(e: unknown): Notice {
  const code = e instanceof ApiError ? e.code : null;
  if (code === 'LAST_ADMIN') return { kind: 'danger', title: 'Modificarea nu s-a făcut.', text: 'Aplicația trebuie să aibă cel puțin un Admin activ.' };
  if (code === 'SELF_CHANGE') return { kind: 'danger', title: 'Modificarea nu s-a făcut.', text: 'Contul propriu nu se modifică aici.' };
  if (code === 'NOT_FOUND') return { kind: 'danger', title: 'Contul nu mai există.', text: 'Reîncărcați pagina.' };
  if (code === 'FORBIDDEN') return { kind: 'danger', title: 'Nu aveți drept.', text: 'Doar Admin-ul gestionează utilizatorii.' };
  return { kind: 'danger', title: 'Modificarea nu s-a făcut.', text: 'Serverul nu a răspuns. Încercați din nou.' };
}

/** Un <dialog> modal deschis de React: focus pe primul câmp, Esc închide (onClose). */
function Modal({ open, onClose, labelledBy, describedBy, alert, children }: {
  open: boolean; onClose: () => void; labelledBy: string; describedBy?: string; alert?: boolean; children: ReactNode;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const d = ref.current;
    if (!d) return;
    if (open && !d.open) d.showModal();
    if (!open && d.open) d.close();
  }, [open]);
  return (
    <dialog ref={ref} className="dialog" role={alert ? 'alertdialog' : undefined} aria-labelledby={labelledBy}
      aria-describedby={describedBy} onClose={onClose}>
      {children}
    </dialog>
  );
}

export default function UsersPage() {
  const me = useMe();
  const [load, setLoad] = useState<Load>({ kind: 'loading' });
  const [notice, setNotice] = useState<Notice>(null);
  const [creating, setCreating] = useState(false);
  const [roleFor, setRoleFor] = useState<User | null>(null);
  const [role, setRole] = useState<Role>('OPERATOR');
  const [deactivating, setDeactivating] = useState<User | null>(null);
  const [busy, setBusy] = useState(false);

  const fetchUsers = useCallback((quiet = false) => {
    if (!quiet) setLoad({ kind: 'loading' });
    return listUsers().then((users) => setLoad({ kind: 'ready', users })).catch(() => setLoad({ kind: 'error' }));
  }, []);
  useEffect(() => { fetchUsers(); }, [fetchUsers]);

  if (!canManageUsers(me?.role)) {
    return (
      <div className="page wide">
        <h1>Utilizatori</h1>
        <div className="banner danger" role="alert"><ErrorIcon /><p><strong>Nu aveți acces la acest ecran.</strong> Doar Admin-ul gestionează utilizatorii.</p></div>
      </div>
    );
  }

  async function run(user: User, action: UserAction) {
    setBusy(true);
    setNotice(null);
    try {
      await userAction(user.id, action);
      const what = action === 'deactivate' ? 'a fost dezactivat' : action === 'activate' ? 'a fost reactivat' : 'a fost deblocat';
      setNotice({ kind: 'success', title: `Contul „${user.username}” ${what}.`,
        text: action === 'deactivate' ? 'Utilizatorul a ieșit din aplicație.' : '' });
    } catch (e) {
      setNotice(errorNotice(e));
    }
    setDeactivating(null);
    await fetchUsers(true);
    setBusy(false);
  }

  async function saveRole(ev: FormEvent) {
    ev.preventDefault();
    if (!roleFor) return;
    setBusy(true);
    setNotice(null);
    try {
      await changeUserRole(roleFor.id, role);
      setNotice({ kind: 'success', title: `Rolul lui „${roleFor.username}” este acum ${ROLE_LABEL[role]}.`,
        text: 'Se aplică la următoarea lui autentificare.' });
    } catch (e) {
      setNotice(errorNotice(e));
    }
    setRoleFor(null);
    await fetchUsers(true);
    setBusy(false);
  }

  function openRole(u: User) {
    setRole(u.role);
    setRoleFor(u);
  }

  return (
    <div className="page wide">
      <div className="titlerow">
        <h1>Utilizatori</h1>
        <span className="spacer" />
        {load.kind === 'ready' && (
          <button type="button" className="btn btn-inline" onClick={() => { setNotice(null); setCreating(true); }}>
            <PlusIcon />Cont nou
          </button>
        )}
      </div>

      {notice && (
        <div className={`banner ${notice.kind}`} role={notice.kind === 'danger' ? 'alert' : 'status'}>
          {notice.kind === 'danger' ? <ErrorIcon /> : <CheckCircleIcon />}
          <p><strong>{notice.title}</strong> {notice.text}</p>
        </div>
      )}

      {load.kind === 'loading' && (
        <>
          <p className="muted" role="status">Se încarcă…</p>
          <div className="sk-stack tight" aria-hidden="true"><span className="sk row" /><span className="sk row" /><span className="sk row" /></div>
        </>
      )}

      {load.kind === 'error' && (
        <div className="banner danger" role="alert">
          <ErrorIcon />
          <div>
            <p><strong>Nu am putut încărca lista de utilizatori.</strong> Serverul nu răspunde. Verificați conexiunea, apoi încercați din nou.</p>
            <div className="actions"><button type="button" className="btn-secondary" onClick={() => fetchUsers()}>Reîncercați</button></div>
          </div>
        </div>
      )}

      {load.kind === 'ready' && (
        <>
          <div>
            <table className="list users">
              <caption className="sr-only">Conturile aplicației</caption>
              <thead>
                <tr>
                  <th scope="col">Nume</th><th scope="col">Utilizator</th><th scope="col">Rol</th><th scope="col">Stare</th>
                  <th scope="col">Ultima autentificare</th><th scope="col"><span className="sr-only">Acțiuni</span></th>
                </tr>
              </thead>
              <tbody>
                {load.users.map((u) => {
                  const self = u.username === me?.username;
                  const st = userStatus(u);
                  return (
                    <tr key={u.id}>
                      <td className="nm" title={u.fullName}>{u.fullName}{self && <span className="you"> (dvs.)</span>}</td>
                      <td className="un" data-l="Utilizator" title={u.username}>{u.username}</td>
                      <td data-l="Rol">{ROLE_LABEL[u.role]}</td>
                      <td data-l="Stare">
                        <span className={`label-tag ${st.kind === 'active' ? 'success' : st.kind === 'locked' ? 'warning' : 'neutral'}`}>
                          {st.kind === 'locked' && <SmallLockIcon />}{st.label}
                        </span>
                      </td>
                      <td className="num" data-l="Ultima autentificare">
                        {u.lastLoginAt ? dateTime(u.lastLoginAt) : <span className="muted">Niciodată</span>}
                      </td>
                      <td className="act">
                        {self ? <span className="hint">Contul propriu nu se modifică aici.</span> : (
                          <>
                            <button type="button" className="btn-quiet" disabled={busy} onClick={() => openRole(u)}
                              aria-label={`Schimbați rolul: ${u.username}`}>Schimbați rolul</button>
                            {u.lockedUntil && (
                              <button type="button" className="btn-quiet" disabled={busy} onClick={() => run(u, 'unlock')}
                                aria-label={`Deblocați: ${u.username}`}>Deblocați</button>
                            )}
                            {u.active ? (
                              <button type="button" className="btn-quiet danger" disabled={busy} onClick={() => setDeactivating(u)}
                                aria-label={`Dezactivați: ${u.username}`}>Dezactivați</button>
                            ) : (
                              <button type="button" className="btn-quiet" disabled={busy} onClick={() => run(u, 'activate')}
                                aria-label={`Reactivați: ${u.username}`}>Reactivați</button>
                            )}
                          </>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          {load.users.length === 1 && (
            <p className="hint">Sunteți singurul utilizator. Creați conturi pentru Operatori și Contabil cu „Cont nou”.</p>
          )}
        </>
      )}

      <NewUserDialog open={creating} onClose={() => setCreating(false)} onCreated={(u) => {
        setCreating(false);
        setNotice({ kind: 'success', title: `Contul „${u.username}” a fost creat.`,
          text: 'Comunicați parola inițială utilizatorului; ea nu se mai afișează.' });
        fetchUsers(true);
      }} />

      <Modal open={roleFor !== null} onClose={() => setRoleFor(null)} labelledBy="ur-h">
        <form onSubmit={saveRole} noValidate>
          <h2 id="ur-h">Schimbați rolul: {roleFor?.fullName}</h2>
          <fieldset className="radios">
            <legend>Rol</legend>
            {ROLES.map((r) => (
              <label key={r}><input type="radio" name="ur-role" checked={role === r} disabled={busy} onChange={() => setRole(r)} /> {ROLE_LABEL[r]}</label>
            ))}
          </fieldset>
          <p className="hint">Rolul nou se aplică la următoarea autentificare a utilizatorului.</p>
          <div className="row">
            <button type="button" className="btn-secondary" onClick={() => setRoleFor(null)} disabled={busy}>Renunțați</button>
            <button type="submit" className="btn btn-inline" disabled={busy} aria-busy={busy || undefined}>
              {busy ? 'Se salvează…' : 'Salvați rolul'}
            </button>
          </div>
        </form>
      </Modal>

      <Modal open={deactivating !== null} onClose={() => setDeactivating(null)} labelledBy="ud-h" describedBy="ud-d" alert>
        <div className="dialog-body">
          <h2 id="ud-h">Dezactivați contul „{deactivating?.username}”?</h2>
          <p id="ud-d">{deactivating?.fullName} nu se mai poate autentifica și iese imediat din aplicație. Facturile emise de el rămân neschimbate. Contul se poate reactiva oricând.</p>
          <div className="row">
            <button type="button" className="btn-secondary" onClick={() => setDeactivating(null)} disabled={busy}>Renunțați</button>
            <button type="button" className="btn-danger" disabled={busy} aria-busy={busy || undefined}
              onClick={() => deactivating && run(deactivating, 'deactivate')}>
              {busy ? 'Se dezactivează…' : 'Dezactivați'}
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
}
