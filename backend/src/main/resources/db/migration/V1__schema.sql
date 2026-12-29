create table users (
    id            uuid primary key,
    email         varchar(160) not null unique,
    password_hash varchar(100) not null,
    full_name     varchar(120) not null,
    phone         varchar(10),
    role          varchar(20)  not null check (role in ('CUSTOMER','ORGANISER','GATE','ADMIN')),
    failed_logins int          not null default 0,
    locked_until  timestamptz,
    created_at    timestamptz  not null
);

create table venues (
    id      uuid primary key,
    name    varchar(120) not null,
    address varchar(200) not null,
    city    varchar(60)  not null
);

create table events (
    id               uuid primary key,
    title            varchar(120)  not null,
    category         varchar(20)   not null check (category in ('MUSIC','COMEDY','THEATRE','SPORTS')),
    language         varchar(60)   not null,
    description      varchar(2000) not null,
    duration_minutes int           not null check (duration_minutes between 15 and 600),
    min_age          int           not null check (min_age between 0 and 21),
    price_premium    numeric(10,2) not null check (price_premium > 0),
    price_gold       numeric(10,2) not null check (price_gold > 0),
    price_silver     numeric(10,2) not null check (price_silver > 0),
    venue_id         uuid          not null references venues,
    organiser_id     uuid          not null references users,
    status           varchar(20)   not null check (status in ('PENDING','APPROVED','REJECTED')),
    review_note      varchar(300),
    created_at       timestamptz   not null
);
create index ix_events_status_category on events (status, category);

create table shows (
    id        uuid primary key,
    event_id  uuid        not null references events,
    starts_at timestamptz not null,
    unique (event_id, starts_at)
);
create index ix_shows_starts on shows (starts_at);

create table coupons (
    code         varchar(20) primary key,
    kind         varchar(10)   not null check (kind in ('PERCENT','FLAT')),
    amount       numeric(10,2) not null check (amount > 0),
    max_discount numeric(10,2),
    min_total    numeric(10,2) not null default 0,
    valid_from   timestamptz   not null,
    valid_until  timestamptz   not null,
    usage_limit  int,
    used         int           not null default 0,
    check (valid_until > valid_from)
);

create table bookings (
    id              uuid primary key,
    reference       varchar(12)   not null unique,
    user_id         uuid          not null references users,
    show_id         uuid          not null references shows,
    status          varchar(12)   not null check (status in ('HELD','CONFIRMED','EXPIRED','CANCELLED','REFUNDED')),
    seat_total      numeric(10,2) not null,
    discount        numeric(10,2) not null default 0,
    fee             numeric(10,2) not null,
    total           numeric(10,2) not null check (total >= 0),
    coupon_code     varchar(20) references coupons,
    hold_expires_at timestamptz   not null,
    ticket_code     varchar(80) unique,
    created_at      timestamptz   not null,
    confirmed_at    timestamptz,
    cancelled_at    timestamptz,
    scanned_at      timestamptz
);
create index ix_bookings_user on bookings (user_id, created_at desc);
create index ix_bookings_hold on bookings (hold_expires_at) where status = 'HELD';
create index ix_bookings_show on bookings (show_id, status);

create table booking_seats (
    id         uuid primary key,
    booking_id uuid          not null references bookings,
    show_id    uuid          not null references shows,
    seat_code  varchar(4)    not null,
    tier       varchar(10)   not null check (tier in ('PREMIUM','GOLD','SILVER')),
    price      numeric(10,2) not null,
    active     boolean       not null default false,
    guarded    boolean       not null default true
);
create index ix_booking_seats_booking on booking_seats (booking_id);
-- The last line of defence: one seat of a show can be sold only once.
create unique index ux_booking_seats_sold on booking_seats (show_id, seat_code) where active and guarded;

create table payments (
    id              uuid primary key,
    booking_id      uuid          not null references bookings,
    idempotency_key varchar(80)   not null,
    gateway_ref     varchar(40)   not null unique,
    amount          numeric(10,2) not null,
    method          varchar(12)   not null check (method in ('UPI','CARD','NET_BANKING')),
    status          varchar(10)   not null check (status in ('PENDING','SUCCESS','FAILED')),
    callback_at     timestamptz,
    created_at      timestamptz   not null
);
create index ix_payments_booking on payments (booking_id, idempotency_key);
create index ix_payments_callback on payments (callback_at) where callback_at is not null;

create table refunds (
    id           uuid primary key,
    booking_id   uuid          not null references bookings,
    payment_id   uuid references payments,
    amount       numeric(10,2) not null check (amount > 0),
    reason       varchar(20)   not null check (reason in ('CANCELLED','LATE_PAYMENT')),
    status       varchar(10)   not null check (status in ('PENDING','COMPLETED')),
    process_at   timestamptz   not null,
    created_at   timestamptz   not null,
    completed_at timestamptz
);
create index ix_refunds_pending on refunds (process_at) where status = 'PENDING';

create table ticket_scans (
    id          uuid primary key,
    booking_id  uuid references bookings,
    show_id     uuid        not null references shows,
    scanned_by  uuid        not null references users,
    result      varchar(20) not null,
    scanned_at  timestamptz not null
);
