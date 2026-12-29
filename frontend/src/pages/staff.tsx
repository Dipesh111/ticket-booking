import { useState, type FormEvent } from 'react';
import { api, ApiError, label, message, rupees, when, type Category, type Page } from '../api';
import { Alert, Field, Loading, Title, useLoad } from '../ui';

interface Venue { id: string; name: string; city: string }
interface MyEvent {
  id: string; title: string; category: Category; status: string; reviewNote: string | null; venue: string; city: string;
  shows: { showId: string; startsAt: string; seatsSold: number; capacity: number; revenue: number; refunded: number }[];
}

/** Reads a form, sends it, and sorts the answer into field errors and a general one. */
function useSend(done: () => void) {
  const [state, setState] = useState<{ error?: string; ok?: string; fields: Record<string, string>; busy: boolean }>({ fields: {}, busy: false });
  async function send(path: string, body: unknown, ok: string, form?: HTMLFormElement) {
    setState({ fields: {}, busy: true });
    try {
      await api(path, { method: 'POST', body });
      form?.reset();
      setState({ fields: {}, busy: false, ok });
      done();
    } catch (e) {
      setState({ fields: e instanceof ApiError ? e.fields : {}, error: message(e), busy: false });
    }
  }
  return { ...state, send };
}
const number = (v: FormDataEntryValue | null) => (v === '' || v === null ? null : Number(v));
/** The browser's local date and time field, as an exact moment. */
const moment = (v: FormDataEntryValue | null) => (v ? new Date(String(v)).toISOString() : null);

export function Organiser() {
  const { data, error, reload } = useLoad(() => api<MyEvent[]>('/organiser/events'), []);
  const venues = useLoad(() => api<Venue[]>('/organiser/venues'), []).data ?? [];
  const [times, setTimes] = useState(1);
  const f = useSend(reload);
  function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const d = new FormData(e.currentTarget);
    f.send('/organiser/events', {
      title: d.get('title'), category: d.get('category') || null, language: d.get('language'), description: d.get('description'),
      durationMinutes: number(d.get('durationMinutes')), minAge: number(d.get('minAge')), pricePremium: number(d.get('pricePremium')),
      priceGold: number(d.get('priceGold')), priceSilver: number(d.get('priceSilver')), venueId: d.get('venueId') || null,
      showTimes: d.getAll('showTimes').filter(Boolean).map(moment),
    }, 'Event sent. An admin will review it before customers can see it.', e.currentTarget);
  }
  const x = f.fields;
  return (
    <main className="wrap">
      <Title>My events</Title>
      {error && <Alert>{error}</Alert>}
      {!data && !error && <Loading />}
      {data?.length === 0 && <p>You have no events yet. Add your first one below.</p>}
      {data?.map((e) => (
        <section key={e.id} className="stack" data-testid="organiser-event">
          <div className="row"><h2>{e.title}</h2><span className={`chip ${e.status}`} data-testid="organiser-event-status">{label(e.status)}</span><span className="muted">{e.venue}, {e.city}</span></div>
          {e.reviewNote && <p>Admin note: {e.reviewNote}</p>}
          <div className="tablebox"><table><thead><tr><th scope="col">Show</th><th scope="col" className="num">Seats sold</th><th scope="col" className="num">Ticket sales</th><th scope="col" className="num">Refunded</th></tr></thead>
            <tbody>{e.shows.map((s) => <tr key={s.showId}><th scope="row">{when(s.startsAt)}</th><td className="num">{s.seatsSold} of {s.capacity}</td><td className="num">{rupees(s.revenue)}</td><td className="num">{rupees(s.refunded)}</td></tr>)}</tbody></table></div>
        </section>
      ))}
      <form className="card" onSubmit={submit} noValidate data-testid="event-form">
        <h2>Add an event</h2>
        <div className="row" style={{ alignItems: 'flex-start' }}>
          <Field label="Title" name="title" error={x.title}>{(p) => <input {...p} />}</Field>
          <Field label="Category" name="category" error={x.category}>{(p) => <select {...p} defaultValue=""><option value="" disabled>Choose</option>{['MUSIC', 'COMEDY', 'THEATRE', 'SPORTS'].map((c) => <option key={c} value={c}>{label(c)}</option>)}</select>}</Field>
          <Field label="Venue" name="venueId" error={x.venueId}>{(p) => <select {...p} defaultValue=""><option value="" disabled>Choose</option>{venues.map((v) => <option key={v.id} value={v.id}>{v.name}, {v.city}</option>)}</select>}</Field>
        </div>
        <Field label="Description" name="description" error={x.description}>{(p) => <textarea {...p} />}</Field>
        <div className="row" style={{ alignItems: 'flex-start' }}>
          <Field label="Language" name="language" error={x.language}>{(p) => <input {...p} />}</Field>
          <Field label="Length (minutes)" name="durationMinutes" error={x.durationMinutes}>{(p) => <input {...p} type="number" />}</Field>
          <Field label="Minimum age" name="minAge" error={x.minAge} hint="0 for all ages.">{(p) => <input {...p} type="number" />}</Field>
        </div>
        <div className="row" style={{ alignItems: 'flex-start' }}>
          <Field label="Premium price (₹)" name="pricePremium" error={x.pricePremium}>{(p) => <input {...p} type="number" step="0.01" />}</Field>
          <Field label="Gold price (₹)" name="priceGold" error={x.priceGold}>{(p) => <input {...p} type="number" step="0.01" />}</Field>
          <Field label="Silver price (₹)" name="priceSilver" error={x.priceSilver}>{(p) => <input {...p} type="number" step="0.01" />}</Field>
        </div>
        <fieldset className="stack"><legend>Shows</legend>
          <div className="row">{Array.from({ length: times }, (_, i) => <div key={i} style={{ flex: '0 1 260px' }}><label className="sr" htmlFor={`show${i}`}>Show {i + 1}</label><input id={`show${i}`} name="showTimes" type="datetime-local" data-testid={`input-show-${i}`} /></div>)}
            {times < 20 && <button type="button" className="link" onClick={() => setTimes(times + 1)}>Add another show</button>}</div>
          {x.showTimes && <span className="soldout" data-testid="error-showTimes">{x.showTimes}</span>}</fieldset>
        {f.error && <Alert testid="event-form-error">{f.error}</Alert>}
        {f.ok && <Alert kind="good" testid="event-form-ok">{f.ok}</Alert>}
        <button className="btn blue" disabled={f.busy} style={{ alignSelf: 'flex-start' }} data-testid="event-submit">Send for approval</button>
      </form>
    </main>
  );
}

interface Summary { confirmed: number; held: number; expired: number; cancelled: number; refunded: number; paid: number; refundsSent: number; refundsPending: number; net: number }
interface Pending { id: string; title: string; category: Category; description: string; venue: string; city: string; pricePremium: number; priceGold: number; priceSilver: number }
interface Row { id: string; reference: string; status: string; email: string; eventTitle: string; startsAt: string; seats: string; total: number }
interface Coupon { code: string; kind: string; amount: number; minTotal: number; maxDiscount: number | null; validFrom: string; validUntil: string; usageLimit: number | null; used: number }

function Review({ e, done }: { e: Pending; done: () => void }) {
  const [note, setNote] = useState('');
  const f = useSend(done);
  const send = (approve: boolean) => f.send(`/admin/events/${e.id}/review`, { approve, note }, '');
  return (
    <section className="card" data-testid="pending-event">
      <div><h3>{e.title}</h3><p className="muted">{label(e.category)} at {e.venue}, {e.city}. {rupees(e.pricePremium)}, {rupees(e.priceGold)} and {rupees(e.priceSilver)}.</p></div>
      <p>{e.description}</p>
      <Field label="Note to the organiser" name={`note-${e.id}`} hint="Needed when you reject.">{(p) => <input {...p} data-testid="review-note" value={note} onChange={(x) => setNote(x.target.value)} />}</Field>
      {f.error && <Alert testid="review-error">{f.error}</Alert>}
      <div className="row"><button className="btn blue" disabled={f.busy} data-testid="approve-event" onClick={() => send(true)}>Approve</button><button className="btn red" disabled={f.busy} data-testid="reject-event" onClick={() => send(false)}>Reject</button></div>
    </section>
  );
}

export function Admin() {
  const summary = useLoad(() => api<Summary>('/admin/summary'), []);
  const pending = useLoad(() => api<Pending[]>('/admin/events/pending'), []);
  const coupons = useLoad(() => api<Coupon[]>('/admin/coupons'), []);
  const [q, setQ] = useState('');
  const [page, setPage] = useState(0);
  const rows = useLoad(() => api<Page<Row>>(`/admin/bookings?size=10&page=${page}&q=${encodeURIComponent(q)}`), [q, page]);
  const f = useSend(coupons.reload);
  function add(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const d = new FormData(e.currentTarget);
    f.send('/admin/coupons', {
      code: String(d.get('code')).trim().toUpperCase(), kind: d.get('kind'), amount: number(d.get('amount')), maxDiscount: number(d.get('maxDiscount')),
      minTotal: number(d.get('minTotal')), usageLimit: number(d.get('usageLimit')), validFrom: moment(d.get('validFrom')), validUntil: moment(d.get('validUntil')),
    }, 'Coupon added.', e.currentTarget);
  }
  const s = summary.data, x = f.fields;
  return (
    <main className="wrap">
      <Title>Admin</Title>
      {summary.error && <Alert>{summary.error}</Alert>}
      {s && <dl className="stats" data-testid="summary">
        <div><dt>Confirmed</dt><dd data-testid="stat-confirmed">{s.confirmed}</dd></div><div><dt>On hold</dt><dd data-testid="stat-held">{s.held}</dd></div><div><dt>Ran out of time</dt><dd>{s.expired}</dd></div><div><dt>Cancelled</dt><dd data-testid="stat-cancelled">{s.cancelled + s.refunded}</dd></div>
        <div><dt>Payments</dt><dd data-testid="stat-paid">{rupees(s.paid)}</dd></div><div><dt>Refunds</dt><dd data-testid="stat-refunds">{rupees(s.refundsSent + s.refundsPending)}</dd></div><div><dt>Payments less refunds</dt><dd data-testid="stat-net">{rupees(s.net)}</dd></div></dl>}
      <section className="stack"><h2>Events to review</h2>
        {pending.data?.length === 0 && <p className="muted" data-testid="nothing-pending">Nothing is waiting.</p>}
        {pending.data?.map((e) => <Review key={e.id} e={e} done={pending.reload} />)}</section>
      <section className="stack"><h2>Bookings</h2>
        <div style={{ maxWidth: 420 }}><label className="sr" htmlFor="find">Find a booking</label><input id="find" type="search" placeholder="Booking ID or email" data-testid="booking-search" value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} /></div>
        {rows.error && <Alert>{rows.error}</Alert>}
        {rows.data?.totalItems === 0 && <p data-testid="no-results">No booking matches.</p>}
        {rows.data && rows.data.items.length > 0 && <div className="tablebox"><table data-testid="admin-bookings"><thead><tr><th scope="col">Booking</th><th scope="col">Customer</th><th scope="col">Event</th><th scope="col">Seats</th><th scope="col" className="num">Total</th><th scope="col">Status</th></tr></thead>
          <tbody>{rows.data.items.map((b) => <tr key={b.id}><th scope="row">{b.reference}</th><td>{b.email}</td><td>{b.eventTitle}<br /><span className="muted">{when(b.startsAt)}</span></td><td>{b.seats}</td><td className="num">{rupees(b.total)}</td><td><span className={`chip ${b.status}`}>{label(b.status)}</span></td></tr>)}</tbody></table></div>}
        {rows.data && rows.data.totalPages > 1 && <nav className="row" aria-label="Pages"><button className="btn" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</button><span>Page {page + 1} of {rows.data.totalPages}</span><button className="btn" disabled={page + 1 >= rows.data.totalPages} onClick={() => setPage(page + 1)}>Next</button></nav>}</section>
      <section className="stack"><h2>Coupons</h2>
        <div className="tablebox"><table data-testid="coupon-table"><thead><tr><th scope="col">Code</th><th scope="col">Discount</th><th scope="col">Rules</th><th scope="col">Valid</th><th scope="col" className="num">Used</th></tr></thead>
          <tbody>{coupons.data?.map((c) => <tr key={c.code}><th scope="row">{c.code}</th><td>{c.kind === 'PERCENT' ? `${c.amount}%` : rupees(c.amount)}</td><td>{[c.minTotal > 0 && `Seats of ${rupees(c.minTotal)} or more`, c.maxDiscount && `Up to ${rupees(c.maxDiscount)} off`].filter(Boolean).join('. ') || 'None'}</td><td>{when(c.validFrom)} to {when(c.validUntil)}</td><td className="num">{c.used}{c.usageLimit !== null && ` of ${c.usageLimit}`}</td></tr>)}</tbody></table></div>
        <form className="card" onSubmit={add} noValidate><h3>Add a coupon</h3>
          <div className="row" style={{ alignItems: 'flex-start' }}><Field label="Code" name="code" error={x.code}>{(p) => <input {...p} />}</Field><Field label="Type" name="kind" error={x.kind}>{(p) => <select {...p}><option value="PERCENT">Percent</option><option value="FLAT">Flat amount</option></select>}</Field><Field label="Amount" name="amount" error={x.amount} hint="Percent or rupees.">{(p) => <input {...p} type="number" />}</Field></div>
          <div className="row" style={{ alignItems: 'flex-start' }}><Field label="Most it can take off (₹)" name="maxDiscount" error={x.maxDiscount} hint="Leave empty for no limit.">{(p) => <input {...p} type="number" />}</Field><Field label="Smallest seat total (₹)" name="minTotal" error={x.minTotal}>{(p) => <input {...p} type="number" />}</Field><Field label="Number of uses" name="usageLimit" error={x.usageLimit} hint="Leave empty for no limit.">{(p) => <input {...p} type="number" />}</Field></div>
          <div className="row" style={{ alignItems: 'flex-start' }}><Field label="Starts" name="validFrom" error={x.validFrom}>{(p) => <input {...p} type="datetime-local" />}</Field><Field label="Ends" name="validUntil" error={x.validUntil}>{(p) => <input {...p} type="datetime-local" />}</Field></div>
          {f.error && <Alert testid="coupon-form-error">{f.error}</Alert>}{f.ok && <Alert kind="good" testid="coupon-form-ok">{f.ok}</Alert>}
          <button className="btn blue" disabled={f.busy} style={{ alignSelf: 'flex-start' }} data-testid="coupon-submit">Add coupon</button></form></section>
    </main>
  );
}

interface Scan { result: string; message: string; reference: string | null; seats: string[]; firstScannedAt: string | null }
const SCAN = { VALID: 'Let them in', ALREADY_USED: 'Already used', CANCELLED: 'Cancelled', WRONG_SHOW: 'Wrong show', NOT_VALID: 'Not valid' } as Record<string, string>;

export function Gate() {
  const shows = useLoad(() => api<{ id: string; title: string; venue: string; startsAt: string }[]>('/gate/shows'), []);
  const [show, setShow] = useState('');
  const [code, setCode] = useState('');
  const [answer, setAnswer] = useState<Scan>();
  const [error, setError] = useState('');
  async function scan(e: FormEvent) {
    e.preventDefault();
    setError('');
    setAnswer(undefined);
    try {
      setAnswer(await api<Scan>('/gate/scan', { method: 'POST', body: { showId: show || null, code } }));
      setCode('');
    } catch (x) {
      setError(x instanceof ApiError && Object.values(x.fields)[0] ? Object.values(x.fields)[0] : message(x));
    }
  }
  return (
    <main className="wrap narrow">
      <Title>Gate check</Title>
      {shows.error && <Alert>{shows.error}</Alert>}
      <form className="stack" onSubmit={scan} noValidate>
        <Field label="Show" name="show">{(p) => <select {...p} value={show} onChange={(e) => { setShow(e.target.value); setAnswer(undefined); }}><option value="" disabled>Choose</option>{shows.data?.map((s) => <option key={s.id} value={s.id}>{s.title}, {when(s.startsAt)}</option>)}</select>}</Field>
        <Field label="Ticket code" name="code" hint="Use a QR scanner that types, or paste the code.">{(p) => <input {...p} value={code} onChange={(e) => setCode(e.target.value)} autoComplete="off" />}</Field>
        <button className="btn gold" data-testid="scan">Check ticket</button>
      </form>
      {error && <Alert testid="scan-error">{error}</Alert>}
      {answer && <section className={`scan ${answer.result}`} role="status" data-testid="scan-result" data-result={answer.result}><strong>{SCAN[answer.result]}</strong><p>{answer.message}</p>
        {answer.reference && <p>{answer.reference}, seats <b data-testid="scan-seats">{answer.seats.join(', ')}</b></p>}{answer.result === 'ALREADY_USED' && answer.firstScannedAt && <p>First used {when(answer.firstScannedAt)}</p>}</section>}
    </main>
  );
}
