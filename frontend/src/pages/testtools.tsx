import { useState, type FormEvent } from 'react';
import { api, message, when } from '../api';
import { Alert, Field, Title, useApp } from '../ui';

interface State { now: string; clockOffsetMinutes: number; holdSeconds: number; bugs: { id: string; level: string; on: boolean }[] }

export function TestTools() {
  const { config } = useApp();
  const [key, setKey] = useState('');
  const [state, setState] = useState<State>();
  const [error, setError] = useState('');
  const [done, setDone] = useState('');
  const [busy, setBusy] = useState(false);
  if (!config.testMode) return <main className="wrap narrow"><Title>Test tools</Title><p>These tools exist only in a test copy of the app.</p></main>;

  async function call(path: string, method: string, body: unknown, ok: string) {
    setBusy(true);
    setError('');
    setDone('');
    try {
      setState(await api<State>('/test' + path, { method, body, headers: { 'X-Test-Key': key } }));
      setDone(ok);
    } catch (e) {
      setError(message(e));
    }
    setBusy(false);
  }
  const bugs = (ids: string[], ok: string) => call('/bugs', 'PUT', { ids }, ok);
  const value = (e: FormEvent<HTMLFormElement>, name: string) => { e.preventDefault(); return Number(new FormData(e.currentTarget).get(name)); };
  const on = state?.bugs.filter((b) => b.on).map((b) => b.id) ?? [];
  return (
    <main className="wrap mid">
      <div className="stack"><Title>Test tools</Title><p style={{ maxWidth: '65ch' }}>Change how this test copy behaves. The bug list shows only numbers, so you can hunt without spoilers.</p></div>
      <form className="row" style={{ alignItems: 'flex-end' }} onSubmit={(e) => { e.preventDefault(); call('/state', 'GET', undefined, ''); }}>
        <Field label="Test key" name="testKey" hint="For a local copy it is local-test-key.">{(p) => <input {...p} value={key} onChange={(e) => setKey(e.target.value)} autoComplete="off" />}</Field>
        <button className="btn blue" disabled={busy} style={{ marginBottom: 30 }} data-testid="open-tools">Open tools</button>
      </form>
      {error && <Alert testid="tools-error">{error}</Alert>}
      {done && <Alert kind="good" testid="tools-ok">{done}</Alert>}
      {state && <>
        <div className="split">
          <section className="side card"><h2>Sample data</h2><p>Deletes everything, loads the sample data again, sets the clock right and turns every bug off.</p><button className="btn red" disabled={busy} data-testid="reset-data" onClick={() => call('/reset', 'POST', undefined, 'Sample data loaded.')}>Reset everything</button></section>
          <form className="side card" onSubmit={(e) => { const n = value(e, 'seconds'); call('/hold', 'PUT', { seconds: n }, `New holds now last ${n} seconds.`); }}><h2>Seat hold</h2><p>A new hold lasts <strong data-testid="hold-seconds">{state.holdSeconds}</strong> seconds.</p><Field label="Seconds" name="seconds" hint="5 to 3600.">{(p) => <input {...p} type="number" defaultValue="20" />}</Field><button className="btn" disabled={busy} data-testid="set-hold">Change</button></form>
          <form className="side card" onSubmit={(e) => call('/clock/advance', 'POST', { minutes: value(e, 'minutes') }, 'Clock moved.')}><h2>Clock</h2><p>The app thinks it is <strong data-testid="app-clock">{when(state.now)}</strong>{state.clockOffsetMinutes > 0 && `, ${state.clockOffsetMinutes} minutes ahead`}.</p><Field label="Minutes forward" name="minutes" hint="1 to 43200, which is 30 days.">{(p) => <input {...p} type="number" defaultValue="5" />}</Field><button className="btn" disabled={busy} data-testid="move-clock">Move forward</button></form>
        </div>
        <section className="card"><div className="row apart"><h2>Practice bugs</h2><span data-testid="bugs-on">{on.length} on</span></div>
          {['EASY', 'MEDIUM', 'HARD'].map((level) => {
            const list = state.bugs.filter((b) => b.level === level);
            return <fieldset key={level}><legend>{level.charAt(0) + level.slice(1).toLowerCase()}</legend><div className="row" style={{ gap: '4px 22px' }}>
              {list.map((b) => <label key={b.id} className="check"><input type="checkbox" checked={b.on} disabled={busy} data-testid={`bug-${b.id}`} onChange={() => bugs(b.on ? on.filter((i) => i !== b.id) : [...on, b.id], `${b.id} is ${b.on ? 'off' : 'on'}.`)} />{b.id}</label>)}
              <button className="link" disabled={busy} data-testid={`bugs-${level}`} onClick={() => bugs([...new Set([...on, ...list.map((b) => b.id)])], 'All of them are on.')}>Turn all on</button></div></fieldset>;
          })}
          <button className="btn" disabled={busy || !on.length} style={{ alignSelf: 'flex-start' }} data-testid="bugs-off" onClick={() => bugs([], 'Every bug is off.')}>Turn every bug off</button></section>
      </>}
    </main>
  );
}
