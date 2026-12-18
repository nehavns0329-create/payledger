# PayLedger

[![CI](https://github.com/nehavns0329-create/payledger/actions/workflows/ci.yml/badge.svg)](https://github.com/nehavns0329-create/payledger/actions/workflows/ci.yml)

A small payments backend I built to practise the problems real payment systems have to solve: **never charging twice, never losing money under concurrency, and keeping an auditable trail of every movement.**

Java 17 · Spring Boot · PostgreSQL · Kafka · Redis · Docker

> This is a learning project with synthetic data only. It is not a production payment system.

## What it does

Users register, open accounts, and transfer money between accounts. Every transfer is written to a double-entry ledger, and a `payment.created` event is published to Kafka through a transactional outbox.

## Architecture

```mermaid
flowchart LR
    Client["Client"] --> API["PayLedger API<br/>Spring Boot<br/>JWT auth + rate limiting"]
    API --> PG[("PostgreSQL<br/>accounts, payments, ledger,<br/>outbox, users")]
    API <--> Redis[("Redis<br/>rate-limit counters<br/>account cache")]
    PG --> Poller["Outbox poller"]
    Poller --> Kafka{{"Kafka<br/>payment.created"}}
    Kafka --> Consumer["Idempotent consumer<br/>retry with backoff"]
    Consumer -.->|"after retries fail"| DLT{{"payment.created.DLT"}}
```

## Features

**Money safety**
- **Idempotency keys** – a transfer needs an `Idempotency-Key` header. Replaying the same key returns the original payment instead of moving money twice.
- **Optimistic locking** (`@Version`) – concurrent updates to the same account cannot silently overwrite each other. Covered by concurrency tests.
- **Double-entry ledger** – every transfer writes a debit and a credit entry in the same transaction as the balance change.
- **Reconciliation endpoint** – checks that each account balance matches its opening balance plus its ledger entries, and reports any mismatch.

**Messaging**
- **Transactional outbox** – the event is saved in the same database transaction as the payment, then a poller publishes it to Kafka. No event is lost if Kafka is down at that moment.
- **Idempotent consumer** – processed event ids are recorded, so a redelivered event is not handled twice.
- **Retry with backoff and a dead-letter topic** – events that keep failing are moved to `payment.created.DLT`.

**Security and protection**
- **JWT authentication** (HS256), BCrypt password hashing, and `USER` / `ADMIN` roles. The reconciliation endpoint is admin-only.
- **Redis rate limiting** – fixed window per user (or per IP for auth routes). Returns `429` with a `Retry-After` header.
- **Redis cache-aside for account lookups** – 60 s TTL, evicted after the transaction commits so a concurrent read cannot re-cache an old balance. Money movement never reads balances from the cache.
- Both Redis features **fail open**: if Redis is down, requests still succeed.

**Also**
- **Bulk payments** from a CSV upload, one transaction per row, so one bad row does not fail the whole file.
- **Flyway** migrations, schema validated by Hibernate (`ddl-auto: validate`).
- **28 automated tests**, including Testcontainers integration tests (Postgres, Kafka) and concurrency tests.
- **GitHub Actions CI** builds and runs the full test suite on every push.

## Quick start

You only need Docker.

```bash
git clone https://github.com/nehavns0329-create/payledger.git
cd payledger
docker compose up -d --build
```

This starts PostgreSQL, Kafka, Redis and the app. The API is at `http://localhost:8080`. Flyway creates the schema on first start.

Stop everything with `docker compose down` (add `-v` to also delete the database volume).

## Try it

```bash
# 1. Register and log in
curl -s -X POST http://localhost:8080/api/v1/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"Demo#12345"}'

TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"demo","password":"Demo#12345"}' | grep -o 'eyJ[^"]*')

# 2. Create two accounts (copy the returned ids)
curl -s -X POST http://localhost:8080/api/v1/accounts \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"holderName":"Asha","openingBalance":1000.00,"currency":"INR"}'

curl -s -X POST http://localhost:8080/api/v1/accounts \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"holderName":"Ravi","openingBalance":500.00,"currency":"INR"}'

# 3. Transfer money (send the same Idempotency-Key twice: money moves once)
curl -s -X POST http://localhost:8080/api/v1/payments \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: demo-1' \
  -d '{"fromAccountId":"<ASHA_ID>","toAccountId":"<RAVI_ID>","amount":25.00,"currency":"INR"}'
```

## API

A ready-to-run request collection for every endpoint is in [`docs/api.http`](docs/api.http). Open it in IntelliJ IDEA and click the green play icon next to a request.

| Method | Path | Auth | Purpose |
|---|---|---|---|
| POST | `/api/v1/auth/register` | none | Create a user |
| POST | `/api/v1/auth/login` | none | Get a JWT |
| POST | `/api/v1/accounts` | user | Open an account |
| GET | `/api/v1/accounts/{id}` | user | Read an account (cached) |
| POST | `/api/v1/payments` | user | Transfer money (needs `Idempotency-Key`) |
| GET | `/api/v1/payments/{id}` | user | Read a payment |
| POST | `/api/v1/payments/bulk` | user | Upload a CSV (`fromAccountId,toAccountId,amount,currency`) with a `Batch-Id` header |
| GET | `/api/v1/reconciliation` | admin | Check balances against the ledger |

To try the admin endpoint locally, promote your user in the database:

```bash
docker exec payledger-db psql -U payledger -d payledger \
  -c "UPDATE app_users SET role='ADMIN' WHERE username='demo';"
```

Then log in again to get a token that carries the new role.

## Design decisions

- **Outbox instead of publishing to Kafka inside the request.** Writing the event with the payment in one transaction means the database and Kafka can never disagree.
- **Optimistic locking instead of row locks for transfers.** Conflicts are rare and detected cheaply; a conflicting writer gets an error rather than waiting.
- **Evict the cache after commit, not before.** Evicting earlier lets a concurrent read put the old balance back.
- **Fail open on Redis.** Redis improves performance and protects the API, but is not required for correctness, so an outage should not take payments down.

## Known limitations

- The rate limiter is a fixed window, so a burst can pass at a window boundary. A sliding window or token bucket would fix that.
- A cache read that started just before a commit can still store a stale value, bounded by the 60 s TTL. Versioned cache keys would remove it.
- One outbox poller. Scaling to several would need `SELECT ... FOR UPDATE SKIP LOCKED`.
- The default JWT secret in `application.yml` is for local use only. Set the `JWT_SECRET` environment variable for anything else.
- An optimistic-lock conflict is returned to the client; there is no automatic retry yet.
- Replaying an idempotency key returns the original payment with `201` again; `200` would be the more conventional status for a replay.

## Tech stack

Java 17, Spring Boot, Spring Security (OAuth2 resource server / Nimbus JWT), Spring Data JPA, Spring Kafka, Spring Data Redis, PostgreSQL 16, Kafka, Redis 7, Flyway, Testcontainers, Docker Compose, Maven, GitHub Actions.