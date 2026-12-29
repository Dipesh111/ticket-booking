import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { api, ApiError, day, file, label, message, newKey, rupees, time, when, type Booking, type Page, type Payment, type Quote } from '../api';
import { Alert, Loading, Title, useApp, useLoad } from '../ui';

const METHODS = [['UPI', 'UPI'], ['CARD', 'Card'], ['NET_BANKING', 'Net banking']];
const RESULTS = [['SUCCESS', 'Success'], ['DECLINED', 'Declined'], ['TIMEOUT', 'No answer'], ['DUPLICATE_CALLBACK', 'Answers twice']];

function Price({ b }: { b: Booking }) {
  return (
    <>
      <dl className="facts">
        <dt>{b.seats.length} {b.seats.length === 1 ? 'seat' : 'seats'}</dt><dd data-testid="price-seats">{rupees(b.seatTotal)}</dd>
        {b.discount > 0 && <><dt>Coupon {b.couponCode}</dt><dd data-testid="price-discount">−{rupees(b.discount)}</dd></>}
        <dt>Booking fee</dt><dd data-testid="price-fee">{rupees(b.fee)}</dd>
      </dl>
      <dl className="facts total"><dt>Total</dt><dd data-testid="price-total">{rupees(b.total)}</dd></dl>
    </>
  );
}

export function Checkout() {
  const { id } = useParams();
  const { user, config } = useApp();
  const go = useNavigate();
  const [b, setB] = useState<Booking>();
  const [left, setLeft] = useState(0);
  const [method, setMethod] = useState('UPI');
  const [simulate, setSimulate] = useState('SUCCESS');
  const [code, setCode] = useState('');
  const [couponError, setCouponError] = useState('');
  const [error, setError] = useState('');
  const [waiting, setWaiting] = useState(false);
  const [busy, setBusy] = useState(false);
  // One key for each attempt: a repeat of the same attempt can never charge twice.
  const key = useRef(newKey());

  function show(next: Booking) {
    if (next.status === 'CONFIRMED') go(`/bookings/${next.id}`, { replace: true });
    setB(next);
    setLeft(next.holdSecondsLeft);
    if (next.payments.some((p) => p.status === 'PENDING')) setWaiting(true);
  }
  const refresh = () => api<Booking>(`/bookings/${id}`).then(show).catch((e) => setError(message(e)));
  useEffect(() => { refresh(); }, [id]);
  useEffect(() => {
    if (b?.status !== 'HELD') return;
    const t = setInterval(() => setLeft((n) => Math.max(0, n - 1)), 1000);
    return () => clearInterval(t);
  }, [b?.status]);
  // At zero, and while a payment is being checked, the server has the last word.
  useEffect(() => {
    if (b?.status !== 'HELD' || (left > 0 && !waiting)) return;
    const t = setInterval(refresh, 2000);
    return () => clearInterval(t);
  }, [b?.status, left > 0, waiting]);

  if (!b) return error ? <main className="wrap"><Alert>{error}</Alert><Link to="/">Go to events</Link></main> : <Loading />;
  if (b.status !== 'HELD') {
    const late = b.payments.some((p) => p.status === 'PENDING') || b.refunds.length > 0;
    return (
      <main className="wrap narrow">
        <Title>Time is up</Title>
        <p data-testid="hold-expired">Your seats were released{late ? '. If your payment goes through late, we refund the full amount' : ' and you were not charged'}.</p>
        <Link className="btn gold" to={`/shows/${b.showId}/seats`} data-testid="choose-again">Choose seats again</Link>
        {late && <Link to={`/bookings/${b.id}`}>See the payment and refund</Link>}
      </main>
    );
  }

  async function coupon(remove: boolean) {
    setCouponError('');
    try {
      show(await api<Booking>(`/bookings/${id}/coupon`, remove ? { method: 'DELETE' } : { method: 'POST', body: { code } }));
      setCode('');
    } catch (e) {
      setCouponError(e instanceof ApiError && e.fields.code ? e.fields.code : message(e));
    }
  }
  async function pay() {
    setBusy(true);
    setError('');
    try {
      const p = await api<Payment>(`/bookings/${id}/payments`, {
        method: 'POST', headers: { 'Idempotency-Key': key.current }, body: { method, ...(config.testMode && { simulate }) },
      });
      if (p.status === 'SUCCESS') { go(`/bookings/${id}`, { replace: true }); return; }
      if (p.status === 'PENDING') setWaiting(true);
      else {
        key.current = newKey();
        setError('Payment declined. You were not charged. Try again or choose another way to pay.');
      }
    } catch (e) {
      // Without an answer we keep the key, so that trying again cannot charge twice.
      setError(message(e));
      if (e instanceof ApiError && e.status > 0) refresh();
    }
    setBusy(false);
  }
  const clock = `${Math.floor(left / 60)}:${String(left % 60).padStart(2, '0')}`;
  return (
    <main className="wrap mid">
      <div className="split">
        <section className="main stack" style={{ gap: 24 }}>
          <Title>Pay for your tickets</Title>
          <p>We will email the tickets to <strong data-testid="ticket-email">{user?.email}</strong>.</p>
          <div className="stack" role="group" aria-label="Pay with"><h2>Pay with</h2>
            <div className="picks">{METHODS.map(([v, t]) => <button key={v} type="button" className="pick" aria-pressed={method === v} data-testid={`method-${v}`} onClick={() => setMethod(v)}>{t}</button>)}</div></div>
          {config.testMode && (
            <div className="sim" role="group" aria-label="Test payment result"><h2>Test payment result</h2><p>No real money moves. Choose how the payment service should answer.</p>
              <div className="picks">{RESULTS.map(([v, t]) => <button key={v} type="button" className="pick" aria-pressed={simulate === v} data-testid={`simulate-${v}`} onClick={() => setSimulate(v)}>{t}</button>)}</div></div>
          )}
          {waiting && <Alert kind="info" testid="payment-pending">The payment service has not answered yet. We are checking, so do not pay again.</Alert>}
          {error && <Alert testid="payment-error">{error}</Alert>}
        </section>
        <aside className="side card">
          <div className="timer"><span>Seats held for</span><strong role="timer" data-testid="hold-timer">{clock}</strong></div>
          <div><h2 data-testid="checkout-event">{b.eventTitle}</h2><p>{when(b.startsAt)}, {b.venue}</p><p>Seats <strong data-testid="checkout-seats">{b.seats.map((s) => s.code).join(', ')}</strong></p>
            <Link to={`/shows/${b.showId}/seats`} data-testid="change-seats">Change seats</Link></div>
          {b.couponCode ? <div className="row apart"><span data-testid="coupon-applied">{b.couponCode} applied</span><button className="link" data-testid="coupon-remove" onClick={() => coupon(true)}>Remove</button></div> : (
            <form className={`field${couponError ? ' wrong' : ''}`} onSubmit={(e) => { e.preventDefault(); coupon(false); }}><label htmlFor="coupon">Coupon code</label>
              <div style={{ display: 'flex', gap: 8 }}><input id="coupon" data-testid="coupon-code" value={code} maxLength={20} onChange={(e) => setCode(e.target.value)} aria-describedby="coupon-note" /><button className="btn" data-testid="coupon-apply">Apply</button></div>
              <span id="coupon-note" className="note" role="status" data-testid="coupon-error">{couponError}</span></form>
          )}
          <Price b={b} />
          <button className="btn gold" disabled={busy || waiting || left === 0} data-testid="pay" onClick={pay}>Pay {rupees(b.total)}</button>
        </aside>
      </div>
    </main>
  );
}

const HEADINGS = { HELD: 'Waiting for payment', CONFIRMED: 'Your seats are booked', EXPIRED: 'This booking ran out of time', CANCELLED: 'Booking cancelled', REFUNDED: 'Booking cancelled and refunded' };

export function BookingPage() {
  const { id } = useParams();
  const { data: loaded, error, reload } = useLoad(() => api<Booking>(`/bookings/${id}`), [id]);
  const [b, setB] = useState<Booking>();
  const [qr, setQr] = useState('');
  const [quote, setQuote] = useState<Quote>();
  const [problem, setProblem] = useState('');
  const [busy, setBusy] = useState(false);
  useEffect(() => setB(loaded), [loaded]);
  useEffect(() => {
    if (b?.status !== 'CONFIRMED') { setQr(''); return; }
    let url = '', current = true;
    file(`/bookings/${b.id}/qr`).then((f) => { if (current) { url = URL.createObjectURL(f); setQr(url); } }).catch((e) => current && setProblem(message(e)));
    return () => { current = false; if (url) URL.revokeObjectURL(url); };
  }, [b?.id, b?.status]);
  // Payments and refunds still on their way: look again until they arrive.
  const moving = b && (b.refunds.some((r) => r.status === 'PENDING') || b.payments.some((p) => p.status === 'PENDING'));
  useEffect(() => {
    if (!moving) return;
    const t = setInterval(reload, 2000);
    return () => clearInterval(t);
  }, [moving, reload]);

  if (!b) return error ? <main className="wrap"><Alert testid="booking-error">{error}</Alert><Link to="/bookings">Go to my bookings</Link></main> : <Loading />;
  const active = b.status === 'CONFIRMED';
  async function act(work: () => Promise<void>) {
    setBusy(true);
    setProblem('');
    try { await work(); } catch (e) { setProblem(message(e)); }
    setBusy(false);
  }
  const download = () => act(async () => {
    const url = URL.createObjectURL(await file(`/bookings/${id}/ticket`));
    Object.assign(document.createElement('a'), { href: url, download: `ticket-${b.reference}.pdf` }).click();
    setTimeout(() => URL.revokeObjectURL(url), 10_000);
  });
  const cancel = () => act(async () => { setB(await api<Booking>(`/bookings/${id}/cancel`, { method: 'POST' })); setQuote(undefined); });
  return (
    <main className="wrap mid">
      <div className="stack" style={{ gap: 6 }}><Title>{HEADINGS[b.status]}</Title>
        {active && <p className="muted">{b.scannedAt ? 'This ticket was used at the gate.' : 'We emailed you the ticket. Show this code at the gate.'}</p>}</div>
      <article className={active ? 'ticket' : 'ticket off'}>
        <div className="left"><div><h2 data-testid="booking-event">{b.eventTitle}</h2><p>{b.venue}, {b.address}, {b.city}</p></div>
          <dl><div><dt>Date</dt><dd>{day(b.startsAt)}</dd></div><div><dt>Time</dt><dd>{time(b.startsAt)}</dd></div>
            <div><dt>Seats</dt><dd data-testid="booking-seats">{b.seats.map((s) => s.code).join(', ')}</dd></div><div><dt>Section</dt><dd>{[...new Set(b.seats.map((s) => label(s.tier)))].join(', ')}</dd></div></dl></div>
        <div className="stub">{qr && <img src={qr} alt={`QR code for booking ${b.reference}`} data-testid="booking-qr" />}
          <span className={`chip ${b.status}`} data-testid="booking-status">{label(b.status)}</span><span>Booking ID</span><strong data-testid="booking-reference">{b.reference}</strong></div>
      </article>
      {problem && <Alert testid="booking-error">{problem}</Alert>}
      {b.status === 'HELD' && <Link className="btn gold" to={`/checkout/${b.id}`} style={{ alignSelf: 'flex-start' }}>Continue to payment</Link>}
      {active && !quote && <div className="row"><button className="btn blue" disabled={busy} data-testid="download-ticket" onClick={download}>Download PDF</button>
        <button className="btn red" disabled={busy} data-testid="cancel-booking" onClick={() => act(async () => setQuote(await api<Quote>(`/bookings/${id}/cancellation`)))}>Cancel booking</button></div>}
      {quote && <section className="card" aria-label="Cancel booking">
        <h2>{quote.allowed ? 'Cancel this booking?' : 'This booking cannot be cancelled'}</h2>
        <p data-testid="cancel-quote">{!quote.allowed ? 'The ticket has been used or the show has started.'
          : quote.refundAmount > 0 ? `You will get ${rupees(quote.refundAmount)} back, which is ${quote.refundPercent}% of what you paid for the seats. The ${rupees(quote.feeKept)} booking fee is not refunded. This cannot be undone.`
          : 'The show starts in less than 4 hours, so you will not get any money back. This cannot be undone.'}</p>
        <div className="row">{quote.allowed && <button className="btn redfill" disabled={busy} data-testid="confirm-cancel" onClick={cancel}>Cancel booking</button>}
          <button className="btn" data-testid="keep-booking" onClick={() => setQuote(undefined)}>{quote.allowed ? 'Keep booking' : 'Close'}</button></div></section>}
      <div className="split">
        <section className="side card"><h2>Price</h2><Price b={b} /></section>
        <section className="side card"><h2>Payments and refunds</h2>
          {b.payments.length + b.refunds.length === 0 ? <p className="muted">Nothing was charged.</p> : <dl className="facts">
            {b.payments.map((p) => [<dt key={p.id} data-testid="payment-line">{label(p.method)} payment, {p.status === 'SUCCESS' ? 'paid' : p.status === 'FAILED' ? 'declined' : 'being checked'}</dt>, <dd key={p.id + 'a'}>{rupees(p.amount)}</dd>])}
            {b.refunds.map((r, i) => [<dt key={i} data-testid="refund-line">Refund, {r.status === 'COMPLETED' ? 'sent' : 'on its way'}</dt>, <dd key={i + 'a'} data-testid="refund-amount">{rupees(r.amount)}</dd>])}</dl>}
        </section>
      </div>
    </main>
  );
}

export function MyBookings() {
  const [page, setPage] = useState(0);
  const { data, error } = useLoad(() => api<Page<Booking>>(`/bookings?page=${page}`), [page]);
  return (
    <main className="wrap mid">
      <Title>My bookings</Title>
      {error && <Alert>{error}</Alert>}
      {!data && !error && <Loading />}
      {data?.totalItems === 0 && <p data-testid="no-bookings">You have no bookings yet. <Link to="/">Find an event</Link></p>}
      {data && data.items.length > 0 && <div className="tablebox"><table data-testid="bookings-table"><thead><tr><th scope="col">Booking</th><th scope="col">Event</th><th scope="col">Seats</th><th scope="col" className="num">Total</th><th scope="col">Status</th></tr></thead>
        <tbody>{data.items.map((b) => <tr key={b.id} data-testid="booking-row"><th scope="row"><Link to={b.status === 'HELD' ? `/checkout/${b.id}` : `/bookings/${b.id}`} data-testid={`open-${b.reference}`}>{b.reference}</Link></th>
          <td>{b.eventTitle}<br /><span className="muted">{when(b.startsAt)}</span></td><td>{b.seats.map((s) => s.code).join(', ')}</td><td className="num">{rupees(b.total)}</td><td><span className={`chip ${b.status}`}>{label(b.status)}</span></td></tr>)}</tbody></table></div>}
      {data && data.totalPages > 1 && <nav className="row" aria-label="Pages"><button className="btn" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</button><span>Page {page + 1} of {data.totalPages}</span><button className="btn" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Next</button></nav>}
    </main>
  );
}
