import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react';
import { Link, NavLink, Navigate, Outlet, useLocation, useNavigate } from 'react-router';
import { api, message, savedSession, saveSession, setZone, type Category, type Config, type Role, type Session, type User } from './api';

interface App { user: User | null; config: Config; signIn: (s: Session) => void; signOut: () => void }
const AppContext = createContext<App>(null!);
export const useApp = () => useContext(AppContext);

export function AppProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(() => savedSession()?.user ?? null);
  const [config, setConfig] = useState<Config | null>(null);
  const [error, setError] = useState('');
  const load = useCallback(() => {
    setError('');
    api<Config>('/config').then((c) => { setZone(c.timeZone); setConfig(c); }).catch((e) => setError(message(e)));
  }, []);
  useEffect(load, [load]);
  useEffect(() => {
    const out = () => { saveSession(null); setUser(null); };
    window.addEventListener('ticketbooking:signed-out', out);
    return () => window.removeEventListener('ticketbooking:signed-out', out);
  }, []);
  if (error) {
    return <main className="wrap narrow"><Alert testid="app-error">{error}</Alert><button className="btn" onClick={load}>Try again</button></main>;
  }
  if (!config) return <Loading />;
  return (
    <AppContext.Provider value={{
      user, config,
      signIn: (s) => { saveSession(s); setUser(s.user); },
      signOut: () => { saveSession(null); setUser(null); },
    }}>{children}</AppContext.Provider>
  );
}

export const homeOf = (role: Role) =>
  role === 'ORGANISER' ? '/organiser' : role === 'ADMIN' ? '/admin' : role === 'GATE' ? '/gate' : '/';

export function Layout() {
  const { user, config, signOut } = useApp();
  const go = useNavigate();
  return (
    <>
      <header className="top">
        <div className="wrap bar">
          <Link to="/" className="logo" data-testid="nav-home">Ticket Booking</Link>
          <nav aria-label="Main">
            {config.testMode && <NavLink to="/test-tools" data-testid="nav-test-tools">Test tools</NavLink>}
            {user?.role === 'ORGANISER' && <NavLink to="/organiser" data-testid="nav-organiser">My events</NavLink>}
            {user?.role === 'ADMIN' && <NavLink to="/admin" data-testid="nav-admin">Admin</NavLink>}
            {(user?.role === 'GATE' || user?.role === 'ADMIN') && <NavLink to="/gate" data-testid="nav-gate">Gate check</NavLink>}
            {user && <NavLink to="/bookings" data-testid="nav-bookings">My bookings</NavLink>}
            {user && <span className="who" data-testid="nav-user">{user.fullName}</span>}
            {user
              ? <button className="btn line" data-testid="nav-sign-out" onClick={() => { signOut(); go('/'); }}>Sign out</button>
              : <Link className="btn blue" to="/login" data-testid="nav-sign-in">Sign in</Link>}
          </nav>
        </div>
      </header>
      <Outlet />
    </>
  );
}

export function Guard({ roles }: { roles?: Role[] }) {
  const { user } = useApp();
  const at = useLocation();
  if (!user) return <Navigate to="/login" replace state={{ from: at.pathname + at.search }} />;
  if (roles && !roles.includes(user.role)) {
    return <main className="wrap narrow"><h1>You cannot open this page</h1><p data-testid="forbidden">Your account does not have access to it.</p><Link to="/">Go to events</Link></main>;
  }
  return <Outlet />;
}

export const Loading = () => <p className="wrap muted" role="status" data-testid="loading">Loading…</p>;

export function Alert({ children, testid = 'error', kind = 'bad' }: { children: ReactNode; testid?: string; kind?: 'bad' | 'good' | 'info' }) {
  return <p className={`alert ${kind}`} role={kind === 'bad' ? 'alert' : 'status'} data-testid={testid}>{children}</p>;
}

export function Title({ children }: { children: string }) {
  useEffect(() => { document.title = `${children} · Ticket Booking`; }, [children]);
  return <h1 data-testid="page-title">{children}</h1>;
}

/** Loads data for a page and says what happened. An older, slower answer never replaces a newer one. */
export function useLoad<T>(load: () => Promise<T>, deps: unknown[]) {
  const [state, setState] = useState<{ data?: T; error?: string }>({});
  const [turn, setTurn] = useState(0);
  useEffect(() => {
    let current = true;
    load().then((data) => current && setState({ data }))
      .catch((e) => current && setState((s) => ({ data: s.data, error: message(e) })));
    return () => { current = false; };
    // The caller decides when to load again.
  }, [...deps, turn]);
  return { ...state, reload: useCallback(() => setTurn((t) => t + 1), []) };
}

interface FieldProps { label: string; name: string; error?: string; hint?: string; children: (p: { id: string; name: string; 'data-testid': string; 'aria-invalid': boolean; 'aria-describedby': string }) => ReactNode }
export function Field({ label, name, error, hint, children }: FieldProps) {
  return (
    <div className={`field${error ? ' wrong' : ''}`}>
      <label htmlFor={name}>{label}</label>
      {children({ id: name, name, 'data-testid': `input-${name}`, 'aria-invalid': !!error, 'aria-describedby': `${name}-note` })}
      <span id={`${name}-note`} className="note" data-testid={error ? `error-${name}` : undefined}>{error ?? hint}</span>
    </div>
  );
}

export function Art({ category, title, whole }: { category: Category; title: string; whole?: boolean }) {
  // The number only varies the picture a little, so that two events of one kind do not look the same.
  const n = [...title].reduce((a, c) => a + c.charCodeAt(0), 0) % 4;
  const box = { viewBox: '0 0 280 210', 'aria-hidden': true, className: 'art', preserveAspectRatio: whole ? 'xMidYMid meet' : 'xMidYMid slice' } as const;
  if (category === 'MUSIC') {
    return <svg {...box} style={{ background: ['#26358C', '#1B2768', '#4A2A7A', '#174E63'][n] }}>
      <circle cx={196 - n * 22} cy="84" r="50" fill="#F2A900" />
      <path d="M50 20l-14 44M90 34l-12 38M128 14l-12 38" stroke="#AEBBF7" strokeWidth="4" strokeLinecap="round" />
      <path d={`M-1400 168q35-22 70 0${"t70 0".repeat(43)}v42H-1400z`} fill="#5D71DB" />
      <g transform="rotate(-24 140 140)"><rect x="80" y="134" width="150" height="12" rx="4" fill="#F6E3B4" /><circle cx="76" cy="140" r="28" fill="#D9632B" /><circle cx="76" cy="140" r="9" fill="#7E3113" /></g>
    </svg>;
  }
  if (category === 'COMEDY') {
    return <svg {...box} style={{ background: ['#F2A900', '#E58A2B', '#EDB73B', '#D98E04'][n] }}>
      <path d="M90 0h100l50 210H40z" fill="#FFD368" /><rect x="137" y="92" width="6" height="118" fill="#151A33" />
      <rect x="122" y="40" width="36" height="60" rx="18" fill="#D9632B" /><path d="M122 62h36M122 76h36" stroke="#7E3113" strokeWidth="3" />
    </svg>;
  }
  if (category === 'THEATRE') {
    return <svg {...box} style={{ background: ['#3A1420', '#1E1A3C', '#2B1A33', '#3A1420'][n] }}>
      <path d="M-1400 0H96q-6 110-60 150L0 210H-1400zM1680 0H184q6 110 60 150l36 60H1680z" fill="#B8323F" />
      <path d="M30 0q0 90-20 140M62 0q0 80-28 130M250 0q0 90 20 140M218 0q0 80 28 130" stroke="#7F1C28" strokeWidth="5" fill="none" />
      <ellipse cx="140" cy="182" rx="66" ry="12" fill="#F6E3B4" /><path d="M118 130h44M122 134v46M158 134v46M118 126V88" stroke="#F2A900" strokeWidth="6" />
    </svg>;
  }
  return <svg {...box} style={{ background: ['#1D6B57', '#17594A', '#276B3D', '#1D6B57'][n] }}>
    <ellipse cx="140" cy="120" rx="120" ry="70" fill="#2C8C72" /><rect x="126" y="76" width="28" height="88" fill="#E4CF9C" />
    <path d="M134 84v14M140 84v14M146 84v14" stroke="#fff" strokeWidth="3" /><circle cx="206" cy="52" r="14" fill="#fff" />
  </svg>;
}
