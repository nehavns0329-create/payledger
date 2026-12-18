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