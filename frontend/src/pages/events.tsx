import { useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router';
import { api, day, label, message, rupees, time, when, type Booking, type EventCard, type EventDetail, type Page, type SeatMap } from '../api';
import { Alert, Art, Loading, Title, useApp, useLoad } from '../ui';

const CATEGORIES = ['MUSIC', 'COMEDY', 'THEATRE', 'SPORTS'];

export function Home() {
  const [params, setParams] = useSearchParams();
  const [text, setText] = useState(params.get('q') ?? '');
  const query = params.toString();
  const { data, error } = useLoad(() => api<Page<EventCard>>('/events?' + query), [query]);
  const cities = useLoad(() => api<string[]>('/cities'), []).data ?? [];
  const page = Number(params.get('page') ?? 0);

  function set(name: string, value: string) {
    const next = new URLSearchParams(params);
    if (value) next.set(name, value);
    else next.delete(name);
    if (name !== 'page') next.delete('page');
    setParams(next, { replace: name === 'q' });
  }
  // Search shortly after the last key, not on every key.
  useEffect(() => {
    if (text === (params.get('q') ?? '')) return;
    const t = setTimeout(() => set('q', text), 350);
    return () => clearTimeout(t);
  }, [text]);

  const featured = query === '' ? data?.items.find((e) => !e.soldOut) : undefined;
  return (
    <main className="wrap">
      {featured && (
        <section className="hero" data-testid="featured">
          <div className="words">
            <span className="date">{when(featured.nextShow)}</span>
            <h2>{featured.title}</h2>
            <p>{featured.venue}, {featured.city}</p>
            <Link className="btn gold" to={`/events/${featured.id}`}>Book from {rupees(featured.fromPrice)}</Link>
          </div>
          <Art category={featured.category} title={featured.title} />
        </section>
      )}
      <Title>Events near you</Title>
      <div className="filters">
        <div><label className="sr" htmlFor="q">Search</label><input id="q" type="search" data-testid="search" placeholder="Search events or venues" value={text} onChange={(e) => setText(e.target.value)} /></div>
        <div><label className="sr" htmlFor="city">City</label>
          <select id="city" data-testid="filter-city" value={params.get('city') ?? ''} onChange={(e) => set('city', e.target.value)}>
            <option value="">All cities</option>{cities.map((c) => <option key={c}>{c}</option>)}
          </select></div>
        <div><label className="sr" htmlFor="date">Date</label><input id="date" type="date" data-testid="filter-date" value={params.get('date') ?? ''} onChange={(e) => set('date', e.target.value)} /></div>
        <div><label className="sr" htmlFor="sort">Sort by</label>
          <select id="sort" data-testid="sort" value={params.get('sort') ?? 'DATE'} onChange={(e) => set('sort', e.target.value)}>
            <option value="DATE">Soonest first</option><option value="PRICE_LOW">Lowest price</option><option value="PRICE_HIGH">Highest price</option><option value="TITLE">A to Z</option>
          </select></div>
      </div>
      <div className="row" role="group" aria-label="Category">
        <button className="pick" aria-pressed={!params.get('category')} data-testid="category-ALL" onClick={() => set('category', '')}>All</button>
        {CATEGORIES.map((c) => <button key={c} className="pick" aria-pressed={params.get('category') === c} data-testid={`category-${c}`} onClick={() => set('category', c)}>{label(c)}</button>)}
      </div>
      {error && <Alert>{error}</Alert>}
      {!data && !error && <Loading />}
      {data && <p className="muted" role="status" data-testid="result-count">{data.totalItems === 0 ? 'No events match. Try another city, date or word.' : `${data.totalItems} ${data.totalItems === 1 ? 'event' : 'events'}`}</p>}
      <div className="events" data-testid="event-list">
        {data?.items.map((e) => (
          <Link key={e.id} className="event" to={`/events/${e.id}`} data-testid="event-card">
            <Art category={e.category} title={e.title} />
            <div className="info">
              <strong data-testid="event-title">{e.title}</strong>
              <span className="muted">{when(e.nextShow)}</span>
              <span className="muted" data-testid="event-venue">{e.venue}, {e.city}</span>
              <span className={e.soldOut ? 'price soldout' : 'price'} data-testid="event-price">{e.soldOut ? 'Sold out' : `From ${rupees(e.fromPrice)}`}</span>
            </div>
          </Link>
        ))}
      </div>
      {data && data.totalPages > 1 && (
        <nav className="row" aria-label="Pages">
          <button className="btn" disabled={page === 0} data-testid="page-previous" onClick={() => set('page', page > 1 ? String(page - 1) : '')}>Previous</button>
          <span data-testid="page-number">Page {page + 1} of {data.totalPages}</span>
          <button className="btn" disabled={page + 1 >= data.totalPages} data-testid="page-next" onClick={() => set('page', String(page + 1))}>Next</button>
        </nav>
      )}
    </main>
  );
}

export function EventPage() {
  const { id } = useParams();
  const { data: e, error } = useLoad(() => api<EventDetail>(`/events/${id}`), [id]);
  const [picked, setPicked] = useState('');
  if (error && !e) return <main className="wrap"><Alert>{error}</Alert><Link to="/">Go to events</Link></main>;
  if (!e) return <Loading />;
  const show = e.shows.find((s) => s.id === picked) ?? e.shows.find((s) => !s.soldOut) ?? e.shows[0];
  const days = [...new Set(e.shows.map((s) => day(s.startsAt)))];
  const hours = Math.floor(e.durationMinutes / 60), minutes = e.durationMinutes % 60;
  return (
    <>
      <div className="banner"><Art category={e.category} title={e.title} whole /></div>
      <main className="wrap split-page">
        <div className="split">
          <div className="main stack" style={{ gap: 26 }}>
            <Title>{e.title}</Title>
            <p className="muted">{label(e.category)}. {e.language}. {hours > 0 && `${hours} h `}{minutes > 0 && `${minutes} min`}. {e.minAge > 0 ? `Ages ${e.minAge} and above.` : 'All ages.'}</p>
            <p style={{ maxWidth: '62ch' }}>{e.description}</p>
            <div><h2>Venue</h2><p data-testid="event-address">{e.venue}, {e.address}, {e.city}</p></div>
            <div className="stack" style={{ gap: 8 }}><h2>Cancellation</h2>
              <dl className="facts" style={{ maxWidth: 480 }}>
                <dt>More than 24 hours before the show</dt><dd>100% refund</dd>
                <dt>4 to 24 hours before</dt><dd>50% refund</dd>
                <dt>Less than 4 hours before</dt><dd>No refund</dd>
              </dl><p className="muted">The booking fee is not refunded.</p></div>
          </div>
          <section className="side card" aria-label="Choose a show">
            {!show ? <p data-testid="no-shows">No more shows are planned.</p> : <>
              <h2>Date</h2>
              <div className="picks">{days.map((d) => <button key={d} className="pick" aria-pressed={day(show.startsAt) === d} data-testid="show-date"
                onClick={() => setPicked((e.shows.find((s) => day(s.startsAt) === d && !s.soldOut) ?? e.shows.find((s) => day(s.startsAt) === d))!.id)}>{d}</button>)}</div>
              <h2>Time</h2>
              <div className="picks">{e.shows.filter((s) => day(s.startsAt) === day(show.startsAt)).map((s) => <button key={s.id} className="pick" aria-pressed={s.id === show.id} data-testid="show-time" onClick={() => setPicked(s.id)}>{time(s.startsAt)}</button>)}</div>
              <dl className="facts"><dt>Premium</dt><dd data-testid="price-premium">{rupees(e.pricePremium)}</dd><dt>Gold</dt><dd data-testid="price-gold">{rupees(e.priceGold)}</dd><dt>Silver</dt><dd data-testid="price-silver">{rupees(e.priceSilver)}</dd></dl>
              {show.soldOut ? <p className="soldout" data-testid="show-sold-out">This show is sold out.</p> : <>
                <p className="muted" data-testid="seats-left">{show.availableSeats} seats left</p>
                <Link className="btn gold" to={`/shows/${show.id}/seats`} data-testid="choose-seats">Choose seats</Link></>}
            </>}
          </section>
        </div>
      </main>
    </>
  );
}

export function SeatsPage() {
  const { id } = useParams();
  const { user } = useApp();
  const go = useNavigate();
  const at = useLocation();
  // Seats chosen before signing in come back with the page.
  const [chosen, setChosen] = useState<string[]>((at.state as { seats?: string[] } | null)?.seats ?? []);
  const [note, setNote] = useState('');
  const [busy, setBusy] = useState(false);
  const { data: map, error, reload } = useLoad(() => api<SeatMap>(`/shows/${id}/seats`), [id, user?.id]);
  const started = useRef(false);

  useEffect(() => {
    let socket: WebSocket | undefined, retry: ReturnType<typeof setTimeout>, closed = false;
    const open = () => {
      socket = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws/shows/${id}`);
      socket.onmessage = reload;
      socket.onclose = () => { if (!closed) retry = setTimeout(() => { reload(); open(); }, 3000); };
    };
    open();
    return () => { closed = true; clearTimeout(retry); socket?.close(); };
  }, [id, reload]);

  useEffect(() => {
    if (!map) return;
    const all = map.rows.flatMap((r) => r.seats);
    if (!started.current) {
      started.current = true;
      const mine = all.filter((s) => s.status === 'YOURS').map((s) => s.code);
      if (mine.length && !chosen.length) setChosen(mine);
    }
    const gone = chosen.filter((c) => all.some((s) => s.code === c && (s.status === 'SOLD' || s.status === 'HELD')));
    if (gone.length && !busy) {
      setChosen((c) => c.filter((x) => !gone.includes(x)));
      setNote(`Someone else has just taken ${gone.join(', ')}.`);
    }
  }, [map]);

  if (error && !map) return <main className="wrap"><Alert>{error}</Alert><Link to="/">Go to events</Link></main>;
  if (!map) return <Loading />;
  const priceOf = (code: string) => map.rows.find((r) => r.row === code[0])!;
  const total = chosen.reduce((sum, c) => sum + priceOf(c).price, 0);

  function toggle(code: string) {
    setNote('');
    // The API enforces the limit. The page leaves one extra click possible, so that the server's answer can be seen too.
    setChosen((c) => (c.includes(code) ? c.filter((x) => x !== code) : [...c, code]));
  }
  async function hold() {
    if (!user) {
      go('/login', { state: { from: `/shows/${id}/seats`, seats: chosen } });
      return;
    }
    setBusy(true);
    try {
      const b = await api<Booking>('/bookings', { method: 'POST', body: { showId: id, seats: chosen } });
      go(`/checkout/${b.id}`);
    } catch (e) {
      setNote(message(e));
      setBusy(false);
      reload();
    }
  }
  const tooMany = chosen.length > map.maxSeats;
  return (
    <main className="wrap">
      <div className="split">
        <section className="main stack">
          <Title>Choose your seats</Title>
          <p className="muted"><Link to={`/events/${map.eventId}`}>{map.eventTitle}</Link>, {when(map.startsAt)}, {map.venue}. Up to {map.maxSeats} seats.</p>
          <div className="card map">
            <div className="inner">
              <svg viewBox="0 0 724 54" role="img" aria-label="Stage"><path d="M60 46Q362 -10 664 46" fill="none" stroke="#26358C" strokeWidth="8" strokeLinecap="round" /><text x="362" y="48" textAnchor="middle" fontSize="17" fontWeight="600" fill="#505A7A">Stage</text></svg>
              {map.rows.map((r, i) => (
                <div key={r.row}>
                  {(i === 0 || map.rows[i - 1].tier !== r.tier) && <h2>{label(r.tier)} {rupees(r.price)}</h2>}
                  <div className="seats"><span className="r">{r.row}</span>
                    {r.seats.map((s) => {
                      const taken = s.status === 'SOLD' || s.status === 'HELD';
                      return <button key={s.code} type="button" className="seat" disabled={taken} aria-pressed={chosen.includes(s.code)}
                        data-testid={`seat-${s.code}`} data-status={s.status} onClick={() => toggle(s.code)}
                        aria-label={`Seat ${s.code}, ${label(r.tier)}, ${taken ? 'not available' : rupees(r.price)}`}>{s.number}</button>;
                    })}
                  </div>
                </div>
              ))}
            </div>
          </div>
          <div className="row" style={{ gap: '10px 26px' }}>
            <span className="key"><i />Available</span><span className="key"><i className="mine" />Your choice</span><span className="key"><i className="gone" />Sold or held by someone else</span>
          </div>
        </section>
        <aside className="side card">
          <h2>Your seats</h2>
          {chosen.length === 0 ? <p className="muted" data-testid="no-seats-chosen">Pick a seat on the map. We hold your seats for a few minutes while you pay.</p> : <>
            <dl className="facts" data-testid="chosen-seats">{chosen.map((c) => [
              <dt key={c} data-testid={`chosen-${c}`}><strong>{c}</strong> {label(priceOf(c).tier)}</dt>, <dd key={c + 'p'}>{rupees(priceOf(c).price)}</dd>])}</dl>
            <dl className="facts total"><dt>Seat total</dt><dd data-testid="seat-total">{rupees(total)}</dd></dl>
          </>}
          {tooMany && <Alert kind="info" testid="seat-limit">You can book up to {map.maxSeats} seats at once.</Alert>}
          {note && <Alert testid="seat-error">{note}</Alert>}
          <button className="btn gold" disabled={!chosen.length || busy} data-testid="continue-to-payment" onClick={hold}>{user ? 'Continue to payment' : 'Sign in to continue'}</button>
        </aside>
      </div>
    </main>
  );
}
