import { createContext, useContext, useState, type ReactNode } from 'react';
import { NavLink, useNavigate } from 'react-router';
import { ApiError, logout, type Me, type Role } from '../api';
import { CheckCircleIcon, ErrorIcon, KeyIcon, LogoutIcon } from '../icons';
import { canSeeReports } from '../reports';
import { canManageUsers } from '../users';
import ChangePasswordDialog from './ChangePasswordDialog';
import ThemeSwitch from './ThemeSwitch';

// DS-p21-app-shell (mocks/DS-p21-app-shell.html): antetul cu „Facturare” și firma, meniul (doar
// ecranele care există), utilizatorul cu rolul, comutatorul de temă (D-068), „Parola mea” (D-067) și
// „Ieșire” (mocks/DS-p21-users.html).

const ROLE_LABEL: Record<Role, string> = { ADMIN: 'Admin', OPERATOR: 'Operator', CONTABIL: 'Contabil' };

type Props =
  | { state: 'loading' }
  | { state: 'error'; onRetry: () => void }
  | { state: 'ready'; me: Me; children: ReactNode };

export default function AppShell(props: Props) {
  return (
    <div className="app">
      <a className="skip" href="#main">Sari la conținut</a>
      {props.state === 'ready' ? <ReadyShell me={props.me}>{props.children}</ReadyShell> : <PendingShell {...props} />}
    </div>
  );
}

function Brand({ companyName }: { companyName: string | null }) {
  return (
    <div className="brand">
      <span className="app-name">Facturare</span>
      {companyName && <span className="company" title={companyName}>{companyName}</span>}
    </div>
  );
}

/** „Rapoarte” doar pentru Admin și Contabil, „Utilizatori” doar pentru Admin (D-012, D-066); până se știe rolul, meniul nu le arată. */
function Nav({ role }: { role: Role | null }) {
  return (
    <nav className="nav" aria-label="Meniu principal">
      <NavLink to="/facturi">Facturi</NavLink>
      <NavLink to="/clienti">Clienți</NavLink>
      <NavLink to="/produse">Produse</NavLink>
      <NavLink to="/incasari">Încasări</NavLink>
      <NavLink to="/sold-clienti">Sold clienți</NavLink>
      <NavLink to="/cursuri-bnr">Cursuri BNR</NavLink>
      {canSeeReports(role ?? undefined) && <NavLink to="/rapoarte">Rapoarte</NavLink>}
      {canManageUsers(role ?? undefined) && <NavLink to="/utilizatori">Utilizatori</NavLink>}
    </nav>
  );
}

function PendingShell(props: { state: 'loading' } | { state: 'error'; onRetry: () => void }) {
  return (
    <>
      <header className="header">
        <Brand companyName={null} />
        <Nav role={null} />
        <div className="user" aria-hidden="true">
          <div className="who"><span className="sk name" /><span className="sk role" /></div>
          <span className="sk btn" />
        </div>
        <ThemeSwitch />
      </header>
      {props.state === 'loading' ? (
        <main className="content" id="main" aria-busy="true">
          <p className="muted" role="status">Se încarcă…</p>
          <div className="sk-stack" aria-hidden="true"><span className="sk title" /><span className="sk block" /></div>
        </main>
      ) : (
        <main className="content" id="main">
          <div className="banner danger" role="alert">
            <ErrorIcon />
            <div>
              <p><strong>Nu am putut încărca datele contului.</strong> Serverul nu răspunde. Verificați conexiunea, apoi încercați din nou.</p>
              <div className="actions"><button type="button" className="btn-secondary" onClick={props.onRetry}>Reîncercați</button></div>
            </div>
          </div>
        </main>
      )}
    </>
  );
}

/** Utilizatorul din sesiune, pentru paginile din cadru (de ex. „Factură nouă” doar pentru Admin și Operator, D-012). */
const MeContext = createContext<Me | null>(null);

export function useMe(): Me | null {
  return useContext(MeContext);
}

/** Admin și Operator emit; Contabilul doar citește (D-012). Serverul verifică oricum fiecare rută. */
export function canWrite(me: Me | null): boolean {
  return me?.role === 'ADMIN' || me?.role === 'OPERATOR';
}

function ReadyShell({ me, children }: { me: Me; children: ReactNode }) {
  const navigate = useNavigate();
  const [logoutState, setLogoutState] = useState<'idle' | 'busy' | 'failed'>('idle');
  const [pwOpen, setPwOpen] = useState(false);
  const [pwChanged, setPwChanged] = useState(false);

  async function onLogout() {
    setLogoutState('busy');
    try {
      await logout();
      navigate('/login', { replace: true });
    } catch (e) {
      // Fără sesiune pe server (expirată între timp): utilizatorul e deja ieșit.
      if (e instanceof ApiError && e.status === 401) navigate('/login', { replace: true });
      else setLogoutState('failed');
    }
  }

  const busy = logoutState === 'busy';
  return (
    <>
      <header className="header">
        <Brand companyName={me.companyName} />
        <Nav role={me.role} />
        <div className="user">
          <div className="who">
            <span className="name" title={me.fullName}>{me.fullName}</span>
            <span className="role">{ROLE_LABEL[me.role]}</span>
          </div>
          <ThemeSwitch />
          <button type="button" className="btn-secondary icon-only" aria-label="Parola mea" title="Parola mea"
            onClick={() => { setPwChanged(false); setPwOpen(true); }}>
            <KeyIcon />
          </button>
          <button type="button" className="btn-secondary" onClick={onLogout} disabled={busy} aria-busy={busy || undefined}>
            <LogoutIcon />
            {busy ? 'Se închide sesiunea…' : 'Ieșire'}
          </button>
        </div>
      </header>
      <main className="content" id="main">
        {logoutState === 'failed' && (
          <div className="banner danger" role="alert">
            <ErrorIcon />
            <div>
              <p><strong>Sesiunea nu s-a putut închide.</strong> Serverul nu a răspuns, așa că sunteți încă autentificat. Încercați din nou.</p>
              <div className="actions"><button type="button" className="btn-secondary" onClick={onLogout}>Încercați din nou</button></div>
            </div>
          </div>
        )}
        {pwChanged && (
          <div className="banner success" role="status">
            <CheckCircleIcon />
            <p><strong>Parola a fost schimbată.</strong> Folosiți parola nouă la următoarea autentificare.</p>
          </div>
        )}
        <MeContext.Provider value={me}>{children}</MeContext.Provider>
      </main>
      <ChangePasswordDialog open={pwOpen} onClose={() => setPwOpen(false)}
        onChanged={() => { setPwOpen(false); setPwChanged(true); }} />
    </>
  );
}
