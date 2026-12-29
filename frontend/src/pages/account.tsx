import { useState, type FormEvent } from 'react';
import { Link, Navigate, useLocation } from 'react-router';
import { api, ApiError, message, type Session } from '../api';
import { Alert, Field, homeOf, Title, useApp } from '../ui';

/** Where to go after signing in: back to the page that asked for it, or to the start page of the role. */
function useNext() {
  const { user } = useApp();
  const state = useLocation().state as { from?: string; seats?: string[] } | null;
  return { done: !!user, to: state?.from ?? (user ? homeOf(user.role) : '/'), state };
}

function useForm(path: string) {
  const { signIn } = useApp();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [fields, setFields] = useState<Record<string, string>>({});
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const body = Object.fromEntries([...new FormData(e.currentTarget)].filter(([, v]) => v !== ''));
    setBusy(true);
    setError('');
    setFields({});
    try {
      signIn(await api<Session>(path, { method: 'POST', body }));
    } catch (x) {
      if (x instanceof ApiError && x.code === 'WEAK_PASSWORD') setFields({ password: x.message });
      else if (x instanceof ApiError && x.code === 'EMAIL_TAKEN') setFields({ email: x.message });
      else if (x instanceof ApiError && Object.keys(x.fields).length) setFields(x.fields);
      else setError(message(x));
      setBusy(false);
    }
  }
  return { busy, error, fields, submit };
}

export function Login() {
  const next = useNext();
  const { config } = useApp();
  const f = useForm('/auth/login');
  if (next.done) return <Navigate to={next.to} replace state={{ seats: next.state?.seats }} />;
  return (
    <main className="wrap narrow">
      <Title>Sign in</Title>
      {f.error && <Alert testid="login-error">{f.error}</Alert>}
      <form className="stack" onSubmit={f.submit} noValidate>
        <Field label="Email" name="email" error={f.fields.email}>{(p) => <input {...p} type="email" autoComplete="email" />}</Field>
        <Field label="Password" name="password" error={f.fields.password}>{(p) => <input {...p} type="password" autoComplete="current-password" />}</Field>
        <button className="btn blue" disabled={f.busy} data-testid="login-submit">Sign in</button>
      </form>
      <p>New here? <Link to="/register" state={next.state} data-testid="go-register">Create an account</Link></p>
      {config.testMode && <Alert kind="info" testid="login-hint">Test copy. Try asha@example.com with the password Password@123.</Alert>}
    </main>
  );
}

export function Register() {
  const next = useNext();
  const f = useForm('/auth/register');
  if (next.done) return <Navigate to={next.to} replace state={{ seats: next.state?.seats }} />;
  return (
    <main className="wrap narrow">
      <Title>Create an account</Title>
      {f.error && <Alert testid="register-error">{f.error}</Alert>}
      <form className="stack" onSubmit={f.submit} noValidate>
        <Field label="Full name" name="fullName" error={f.fields.fullName}>{(p) => <input {...p} autoComplete="name" />}</Field>
        <Field label="Email" name="email" error={f.fields.email} hint="We send your tickets here.">{(p) => <input {...p} type="email" autoComplete="email" />}</Field>
        <Field label="Mobile number (optional)" name="phone" error={f.fields.phone} hint="10 digits, without +91.">{(p) => <input {...p} type="tel" autoComplete="tel-national" />}</Field>
        <Field label="Password" name="password" error={f.fields.password} hint="8 or more characters, with a letter and a number.">{(p) => <input {...p} type="password" autoComplete="new-password" />}</Field>
        <button className="btn blue" disabled={f.busy} data-testid="register-submit">Create account</button>
      </form>
      <p>Already have an account? <Link to="/login" state={next.state}>Sign in</Link></p>
    </main>
  );
}
