# PayLedger

A mini banking and payments service built with Java 17, Spring Boot and PostgreSQL. It focuses on correctness: money transfers that are safe to retry, a double-entry ledger, and protection against concurrent updates.

## Features
- Accounts and money transfers between accounts
- **Idempotent payment API**: the `Idempotency-Key` header makes retries safe (a repeated key returns the original payment and moves no money)
- **Double-entry ledger**: every payment writes one DEBIT and one CREDIT of equal amount in the same transaction
- **Optimistic locking** (`@Version`) to prevent lost updates on concurrent balance changes
- Request validation and consistent error responses (RFC 7807 `ProblemDetail`)
- Schema managed with Flyway migrations
- Unit tests with JUnit 5 and Mockito

## Tech stack
Java 17, Spring Boot, Spring Data JPA, PostgreSQL 16, Flyway, Docker Compose, JUnit 5, Mockito, Maven

## Run locally
1. Start PostgreSQL: `docker compose up -d`
2. Start the app: `./mvnw spring-boot:run`
3. The API runs on `http://localhost:8080`

## API
| Method | Path | Description |
|---|---|---|
| POST | `/api/v1/accounts` | Create an account |
| GET | `/api/v1/accounts/{id}` | Get an account |
| POST | `/api/v1/payments` | Transfer money (requires `Idempotency-Key` header) |
| GET | `/api/v1/payments/{id}` | Get a payment |

### Example
```
curl -X POST localhost:8080/api/v1/accounts -H "Content-Type: application/json" \
  -d '{"holderName":"Asha","openingBalance":1000.00,"currency":"INR"}'

curl -X POST localhost:8080/api/v1/payments -H "Content-Type: application/json" \
  -H "Idempotency-Key: pay-001" \
  -d '{"fromAccountId":"<id>","toAccountId":"<id>","amount":250.00,"currency":"INR"}'
```

### Error responses
| Status | Meaning |
|---|---|
| 400 | Invalid or missing input |
| 404 | Account or payment not found |
| 409 | Concurrent update or duplicate request, safe to retry |
| 422 | Business rule failed (insufficient funds, currency mismatch, same account) |

## Design decisions
- **Money is stored as `NUMERIC(19,2)` and `BigDecimal`**, never floating point.
- **A unique constraint on the idempotency key** guarantees one payment per key, even for simultaneous requests.
- **Each payment writes a DEBIT and a CREDIT in one transaction**, so balances and ledger can never disagree.
- **Optimistic locking** detects two payments changing the same balance at once; the loser gets a 409 and can retry.
- **DTOs** keep the database entities out of the API.

## Tests
`./mvnw test`

## Roadmap
- Kafka with the Outbox pattern for payment events
- Idempotent consumers, retries and dead-letter topic
- Bulk payment file processing and reconciliation job
- JWT security, Redis cache and rate limiting
- Dockerized app and GitHub Actions CI