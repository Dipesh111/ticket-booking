# Ticket Booking

An event ticket booking app, built for practising software testing. Customers pick seats on a live map, pay through a fake payment service and get a QR ticket. Organisers add events, admins approve them, and gate staff check tickets.

**Stack:** Java 21, Spring Boot 4, PostgreSQL 16, Redis 7, React, TypeScript, Nginx, Docker.

## Start it

You need Docker Desktop. In this folder, run:

```
docker compose up --build
```

The first start takes several minutes. Then open:

| What | Address |
|---|---|
| App | http://localhost:3000 |
| API documentation (Swagger) | http://localhost:3000/swagger-ui/index.html |
| Emails the app has sent | http://localhost:8025 |
| Database | `localhost:5432`, database, user and password all `ticketbooking` |

To stop it, press Ctrl+C. To delete all data as well, run `docker compose down -v`.

For Prometheus (http://localhost:9090) and Grafana (http://localhost:3001), start with:

```
docker compose --profile monitoring up --build
```

## Sample accounts

Every password is `Password@123`.

| Email | Role |
|---|---|
| asha@example.com | Customer with three bookings |
| ravi@example.com | Customer without bookings |
| organiser@example.com | Organiser of the sample events |
| organiser2@example.com | Organiser without events |
| gate@example.com | Gate staff |
| admin@example.com | Admin |

Sample coupons: `FIRST10`, `FLAT200`, `EXPIRED20`, `NEXTWEEK`, `LASTONE`, `USEDUP`. The rules are in [docs/requirements.md](docs/requirements.md).

## Made for testing

- **Requirements to test against:** [docs/requirements.md](docs/requirements.md).
- **Stable ids:** buttons, fields and results have a `data-testid`, for example `seat-D7`, `pay` and `hold-timer`.
- **Stable error codes:** every API error has a `code`, for example `SEATS_TAKEN`.
- **Payment results:** on the payment page, or with `simulate` in the API, choose `SUCCESS`, `DECLINED`, `TIMEOUT` or `DUPLICATE_CALLBACK`.
- **Test tools:** open http://localhost:3000/test-tools with the key `local-test-key`, or call `/api/v1/test/...` with the header `X-Test-Key`. You can reset the data, shorten the seat hold, move the clock and switch on practice bugs.
- **Practice bugs:** there are 15, in three levels, and all are off at the start. The answers are in [docs/answer-key.md](docs/answer-key.md). **Don't open that file, or `Bug.java`, until you have tried.**

`POST /api/v1/test/reset` always gives the same data and the same ids, so each automated run can start clean.

## Work on the code

Start only the services with `docker compose up db redis mail`. Then, with Java 21, Maven and Node 22 installed:

```
cd backend
mvn spring-boot:run -Dspring-boot.run.arguments=--app.test-mode=true

cd frontend
npm install
npm run dev
```

The backend tests need a second database, once:

```
docker compose exec db createdb -U ticketbooking ticketbooking_test
cd backend
mvn test
```

## How it fits together

One Spring Boot application, split into packages: `account`, `event`, `booking`, `staff`, `testing` and `common`.

- **A seat cannot be sold twice.** Redis takes the hold in one atomic step. Behind it, a unique index in PostgreSQL refuses a second sale of the same seat.
- **A customer cannot be charged twice for one attempt.** Each attempt has an `Idempotency-Key`, and repeats return the first result.
- **A payment that arrives too late is refunded in full.**
- **Emails, the live seat map and the metrics** react to booking events after the booking is saved. Kafka can be added there later.

## Put it online

```
cp .env.example .env      # then fill in every value
docker compose -f docker-compose.yml -f docker-compose.prod.yml up --build -d
```

This turns off test mode, sample data, simulation, the test tools, the bugs and Swagger. The app refuses to start with the default secrets. Before you share the address:

- Put HTTPS in front, for example with Caddy or Cloudflare. Without it, passwords travel unprotected.
- Set `MAIL_HOST` and `MAIL_PORT` to a real mail server. Otherwise emails go to the test inbox.
- Add venues, and change the role of organiser and gate accounts, in the database. There is no screen for this yet.
- Back up the database.

## Known limits

- **Payments are always fake.** Do not sell real tickets with this app until a real payment service is connected.
- All venues share one 140-seat plan.
- There is no password reset, email confirmation or limit on requests per address.
- Signing out forgets the token in the browser, but the token itself stays valid until it expires after 2 hours.
- The gate page takes typed or pasted codes, or a USB scanner that types. It does not use the camera.
