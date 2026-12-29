export type Role = 'CUSTOMER' | 'ORGANISER' | 'GATE' | 'ADMIN';
export type Category = 'MUSIC' | 'COMEDY' | 'THEATRE' | 'SPORTS';
export type Tier = 'PREMIUM' | 'GOLD' | 'SILVER';
export type BookingStatus = 'HELD' | 'CONFIRMED' | 'EXPIRED' | 'CANCELLED' | 'REFUNDED';

export interface User { id: string; email: string; fullName: string; phone: string | null; role: Role }
export interface Session { token: string; expiresAt: string; user: User }
export interface Config { testMode: boolean; maxSeats: number; feePerSeat: number; timeZone: string }
export interface Page<T> { items: T[]; page: number; size: number; totalItems: number; totalPages: number }
export interface EventCard {
  id: string; title: string; category: Category; language: string; venue: string; city: string;
  nextShow: string; fromPrice: number; availableSeats: number; soldOut: boolean;
}
export interface Show { id: string; startsAt: string; availableSeats: number; soldOut: boolean }
export interface EventDetail {
  id: string; title: string; category: Category; language: string; description: string; durationMinutes: number;
  minAge: number; venue: string; address: string; city: string; pricePremium: number; priceGold: number;
  priceSilver: number; shows: Show[];
}
export interface Seat { code: string; number: number; status: 'AVAILABLE' | 'HELD' | 'SOLD' | 'YOURS' }
export interface SeatRow { row: string; tier: Tier; price: number; seats: Seat[] }
export interface SeatMap {
  showId: string; eventId: string; eventTitle: string; venue: string; startsAt: string; maxSeats: number;
  yourBookingId: string | null; rows: SeatRow[];
}
export interface Payment { id: string; amount: number; method: string; status: 'PENDING' | 'SUCCESS' | 'FAILED'; createdAt: string }
export interface Booking {
  id: string; reference: string; status: BookingStatus; showId: string; eventId: string; eventTitle: string;
  category: Category; venue: string; address: string; city: string; startsAt: string;
  seats: { code: string; tier: Tier; price: number }[]; seatTotal: number; discount: number; couponCode: string | null;
  fee: number; total: number; holdSecondsLeft: number; ticketCode: string | null; createdAt: string;
  confirmedAt: string | null; cancelledAt: string | null; scannedAt: string | null; payments: Payment[];
  refunds: { amount: number; reason: 'CANCELLED' | 'LATE_PAYMENT'; status: 'PENDING' | 'COMPLETED' }[];
}
export interface Quote { allowed: boolean; refundPercent: number; refundAmount: number; feeKept: number }

export class ApiError extends Error {
  constructor(public status: number, public code: string, message: string, public fields: Record<string, string> = {}) {
    super(message);
  }
}

const KEY = 'ticketbooking.session';

export function savedSession(): Session | null {
  try {
    const s = JSON.parse(localStorage.getItem(KEY) ?? 'null') as Session | null;
    return s && new Date(s.expiresAt) > new Date() ? s : null;
  } catch {
    return null;
  }
}

export function saveSession(s: Session | null) {
  if (s) localStorage.setItem(KEY, JSON.stringify(s));
  else localStorage.removeItem(KEY);
}

interface Options { method?: string; body?: unknown; headers?: Record<string, string> }

async function send(path: string, { method = 'GET', body, headers = {} }: Options = {}): Promise<Response> {
  const token = savedSession()?.token;
  let res: Response;
  try {
    res = await fetch('/api/v1' + path, {
      method,
      headers: {
        ...(body !== undefined && { 'Content-Type': 'application/json' }),
        ...(token && { Authorization: `Bearer ${token}` }),
        ...headers,
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, 'OFFLINE', 'We cannot reach the server. Check your connection and try again.');
  }
  // A declined payment (402) is an ordinary answer with a body, not a failure of the call.
  if (!res.ok && !(res.status === 402 && res.headers.get('content-type')?.includes('application/json'))) {
    const p = await res.json().catch(() => ({}));
    if (res.status === 401 && token && p.code === 'UNAUTHORIZED') {
      window.dispatchEvent(new Event('ticketbooking:signed-out'));
    }
    throw new ApiError(res.status, p.code ?? 'ERROR', p.detail ?? 'Something went wrong. Try again.', p.fields);
  }
  return res;
}

export async function api<T>(path: string, options?: Options): Promise<T> {
  const res = await send(path, options);
  return (res.status === 204 ? undefined : await res.json()) as T;
}

export async function file(path: string): Promise<Blob> {
  return (await send(path)).blob();
}

/** Works on plain http too, where crypto.randomUUID does not exist. */
export const newKey = () => Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) => b.toString(16).padStart(2, '0')).join('');

export const message = (e: unknown) => (e instanceof Error ? e.message : 'Something went wrong. Try again.');

let zone = 'Asia/Kolkata';
export const setZone = (z: string) => { zone = z; };
const format = (iso: string, o: Intl.DateTimeFormatOptions) =>
  new Intl.DateTimeFormat('en-IN', { timeZone: zone, ...o }).format(new Date(iso));
export const day = (iso: string) => format(iso, { weekday: 'short', day: 'numeric', month: 'short' });
export const time = (iso: string) => format(iso, { hour: 'numeric', minute: '2-digit', hour12: true }).toUpperCase();
export const when = (iso: string) => `${day(iso)}, ${time(iso)}`;
export const rupees = (n: number) =>
  '₹' + n.toLocaleString('en-IN', { minimumFractionDigits: Number.isInteger(n) ? 0 : 2, maximumFractionDigits: 2 });
export const label = (s: string) => s === 'UPI' ? s : s.charAt(0) + s.slice(1).toLowerCase().replaceAll('_', ' ');
