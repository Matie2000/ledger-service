# ledger-service

A double-entry ledger REST API: the core of a payments system. It manages accounts and money transfers between them, and it is built around the guarantees that make such a system correct: every transfer is two immutable ledger entries written atomically, a normal account can never go below zero, a retried request never moves money twice, and concurrent transfers (including opposite ones) cannot corrupt balances or deadlock. It is a learning project: small, conventional layered Spring Boot code (controller, service, repository) with no clever abstractions, so every line can be read and defended.

## Guarantees

| Guarantee | How it is enforced | Proven by |
|---|---|---|
| **Atomic double entry** | One database transaction locks both accounts, updates both balances, inserts the transfer and exactly two ledger entries (one DEBIT, one CREDIT); a `UNIQUE (transfer_id, direction)` constraint makes a third or duplicate entry impossible. Entries are `@Immutable` and never updated or deleted. | `TransferServiceTest.transferMovesMoneyAndWritesOneDebitAndOneCreditEntry`, `TransferServiceTest.insufficientFundsIsRejectedAndNothingIsWritten`, entry count and trial balance checks in `ConcurrentTransfersTest.randomTransfersFromEightThreadsKeepTheLedgerConsistent` |
| **No overdraft** | `Account.debit` refuses to go below zero for every account except the per-currency `EXTERNAL` account; the database repeats the rule as `CHECK (system_account OR balance >= 0)`. | `AccountTest.normalAccountCannotGoBelowZero`, `TransferServiceTest.insufficientFundsIsRejectedAndNothingIsWritten`, "no balance is negative" in the 8-thread test |
| **Idempotent requests** | `POST` endpoints require an `Idempotency-Key`. The service looks the key up before and again after taking the account locks; a `UNIQUE` constraint on the key is the last line of defence, and the loser of a race catches the violation and returns the winner's transfer. Same key with a different body gives 409. | `TransferServiceTest.replayWithSameKeyAndBodyReturnsOriginalWithoutMovingMoneyAgain`, `TransferServiceTest.loserOfAKeyRaceThatReachesTheUniqueConstraintGetsTheWinnersTransfer`, `ConcurrentTransfersTest.identicalRequestsWithTheSameKeyCreateExactlyOneTransfer`, `ConcurrentTransfersTest.sameKeyWithDifferentBodiesProducesOneTransferAndConflicts` |
| **Deadlock-free locking** | Both account rows are locked with `SELECT ... FOR UPDATE` (`@Lock(PESSIMISTIC_WRITE)`), always the lower account id first (`LockOrdering`), so two opposite transfers never wait for each other in a cycle. | `LockOrderingTest`, `ConcurrentTransfersTest.oppositeTransfersDoNotDeadlock` (A to B and B to A, 300 pairs at once, with a timeout). With the ordering removed this test fails with H2 deadlock errors, which is how it was checked to be meaningful. |

## Tech stack

Java 21, Spring Boot 4.2 (Spring Framework 7, Hibernate 7, Jackson 3), Spring Web MVC, Spring Data JPA, Bean Validation, Flyway, H2 (default) and PostgreSQL, Actuator, JUnit 5, AssertJ, MockMvc, Testcontainers. Build with the Maven wrapper (no Maven install needed).

## How to run

Requires JDK 21.

```bash
./mvnw spring-boot:run
```

The API is then on `http://localhost:8080`. The default profile uses an in-memory H2 database in PostgreSQL compatibility mode, so data disappears when the app stops.

To run against PostgreSQL, provide the connection through environment variables (nothing is stored in the repository):

```bash
export DB_URL=jdbc:postgresql://localhost:5432/ledger
export DB_USER=...
export DB_PASSWORD=...
./mvnw spring-boot:run -Dspring-boot.run.profiles=postgres
```

Flyway creates the schema on startup in both cases.

### API overview

| Method and path | Purpose |
|---|---|
| `POST /api/accounts` | Create an account (`ownerName`, `currency`) |
| `GET /api/accounts/{id}` | Read an account and its balance |
| `POST /api/accounts/{id}/deposits` | Deposit (transfer from EXTERNAL); needs `Idempotency-Key` |
| `POST /api/accounts/{id}/withdrawals` | Withdraw (transfer to EXTERNAL); needs `Idempotency-Key` |
| `POST /api/transfers` | Transfer between two accounts; needs `Idempotency-Key`; 201 on creation, 200 on replay |
| `GET /api/transfers/{id}` | Read a transfer |
| `GET /api/accounts/{id}/entries?page=&size=` | Statement, newest first |
| `GET /api/audit/trial-balance` | Per-currency trial balance |

Errors are RFC 7807 problem details: 400 validation, 404 not found, 409 idempotency conflict, 422 business-rule violation (`insufficient funds`, currency mismatch, same account).

Supported currencies are the ones that have an `EXTERNAL` account seeded in `V2__seed_external_accounts.sql` (USD, EUR, GBP, CHF, PLN, UAH).

### Example session

Responses below were captured from the running app (fresh start; ids 1 to 6 are the seeded `EXTERNAL` accounts).

Create two accounts:

```bash
curl -s -X POST localhost:8080/api/accounts -H 'Content-Type: application/json' \
  -d '{"ownerName":"Alice","currency":"USD"}'
```
```json
{"id":7,"ownerName":"Alice","currency":"USD","balance":0.00,"external":false,"createdAt":"2026-12-01T12:02:16.602020Z"}
```
```bash
curl -s -X POST localhost:8080/api/accounts -H 'Content-Type: application/json' \
  -d '{"ownerName":"Bob","currency":"USD"}'
```
```json
{"id":8,"ownerName":"Bob","currency":"USD","balance":0.00,"external":false,"createdAt":"2026-12-01T12:02:16.999382Z"}
```

Deposit 100.00 into Alice (HTTP 201):

```bash
curl -s -X POST localhost:8080/api/accounts/7/deposits -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: dep-001' -d '{"amount":100.00,"description":"Initial funding"}'
```
```json
{"id":1,"fromAccountId":1,"toAccountId":7,"amount":100.00,"currency":"USD","description":"Initial funding","idempotencyKey":"dep-001","createdAt":"2026-12-01T12:02:17.600001Z"}
```

Transfer 40.00 from Alice to Bob (HTTP 201):

```bash
curl -s -X POST localhost:8080/api/transfers -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: tr-001' \
  -d '{"fromAccountId":7,"toAccountId":8,"amount":40.00,"currency":"USD","description":"Rent share"}'
```
```json
{"id":2,"fromAccountId":7,"toAccountId":8,"amount":40.00,"currency":"USD","description":"Rent share","idempotencyKey":"tr-001","createdAt":"2026-12-01T12:02:17.919147Z"}
```

Repeat the exact same request with the same key: HTTP 200, the same transfer, no money moves again:

```json
{"id":2,"fromAccountId":7,"toAccountId":8,"amount":40.00,"currency":"USD","description":"Rent share","idempotencyKey":"tr-001","createdAt":"2026-12-01T12:02:17.919147Z"}
```

Reuse the key with a different amount (HTTP 409):

```json
{"detail":"Idempotency-Key 'tr-001' was already used with a different request","status":409,"title":"Idempotency conflict","code":"IDEMPOTENCY_KEY_REUSED"}
```

Try to send 500.00 when Alice has 60.00 (HTTP 422):

```json
{"detail":"insufficient funds: account 7 has 60.00, requested 500.00","status":422,"title":"Business rule violated","code":"INSUFFICIENT_FUNDS"}
```

A missing `Idempotency-Key` header (HTTP 400) and an amount with three decimals (HTTP 400):

```json
{"detail":"Required header 'Idempotency-Key' is not present.","status":400,"title":"Bad Request"}
{"detail":"request is invalid","status":400,"title":"Validation failed","code":"VALIDATION_FAILED","errors":[{"message":"must have at most 2 decimal places","field":"amount"}]}
```

Alice's statement (`GET /api/accounts/7/entries?size=10`), newest first:

```json
{"content":[{"id":3,"transferId":2,"direction":"DEBIT","amount":40.00,"counterpartyAccountId":8,"createdAt":"2026-12-01T12:02:17.919147Z"},{"id":2,"transferId":1,"direction":"CREDIT","amount":100.00,"counterpartyAccountId":1,"createdAt":"2026-12-01T12:02:17.600001Z"}],"page":0,"size":10,"totalElements":2,"totalPages":1}
```

Trial balance (`GET /api/audit/trial-balance`). Balances of all USD accounts, EXTERNAL included, add up to exactly 0.00 and total debits equal total credits:

```json
{"balanced":true,"currencies":[{"currency":"CHF","totalBalance":0.00,"totalDebits":0.00,"totalCredits":0.00,"balanced":true},{"currency":"EUR","totalBalance":0.00,"totalDebits":0.00,"totalCredits":0.00,"balanced":true},{"currency":"GBP","totalBalance":0.00,"totalDebits":0.00,"totalCredits":0.00,"balanced":true},{"currency":"PLN","totalBalance":0.00,"totalDebits":0.00,"totalCredits":0.00,"balanced":true},{"currency":"UAH","totalBalance":0.00,"totalDebits":0.00,"totalCredits":0.00,"balanced":true},{"currency":"USD","totalBalance":0.00,"totalDebits":140.00,"totalCredits":140.00,"balanced":true}],"inconsistentAccountIds":[]}
```

## Project structure

```
src/main/java/dev/yefymovych/ledger
  LedgerServiceApplication.java
  config/       ClockConfig                      injected java.time.Clock
  domain/       Account, Transfer, LedgerEntry,  JPA entities and money rules
                EntryDirection, Money
  repository/   Account/Transfer/LedgerEntry     Spring Data repositories, locking and aggregate queries
                Repository, CurrencyTotal
  service/      TransferService                  transaction, locking, idempotency
                LockOrdering                     ascending lock order helper
                TransferCommand, TransferResult  validated request / outcome
                AccountService, StatementService, AuditService (+ report records)
  error/        NotFound, BusinessRule (422), IdempotencyConflict (409), InvalidAmount (400) exceptions
  web/          Account/Transfer/AuditController, ApiExceptionHandler (RFC 7807), dto/ request and response records
src/main/resources
  application.properties, application-postgres.properties
  db/migration/ V1__create_ledger_schema.sql, V2__seed_external_accounts.sql
src/test/java/dev/yefymovych/ledger
  domain/ service/ web/ concurrency/             unit, service, MockMvc and concurrency tests
.github/workflows/ci.yml                         build and test on every push
```

## How to run the tests

```bash
./mvnw -q verify
```

This runs about 65 tests against in-memory H2: unit tests (money, lock ordering, domain rules), service tests for every rule, MockMvc tests for the HTTP contract, and the concurrency tests (8 threads performing 400 random transfers among 6 accounts, opposite transfers, and the idempotency races). The concurrency tests use latches and futures with generous timeouts, never sleeps.

`PostgresConcurrencyTest` reruns the concurrency and idempotency scenarios against a real PostgreSQL container via Testcontainers and `@ServiceConnection`. It is skipped automatically when Docker is not available (`@Testcontainers(disabledWithoutDocker = true)`); in GitHub Actions Docker is present, so it runs there.

## Design decisions

**Why BigDecimal.** Binary floating point cannot represent 0.10 exactly (`0.1 + 0.2 != 0.3`), which is unacceptable for money. Every amount is a `BigDecimal` with scale 2, stored as `NUMERIC(19,2)`. Amounts with more than two decimals are rejected rather than rounded, because silently changing a payment amount is a bug.

**Why pessimistic, ordered locks instead of optimistic retries.** A transfer reads two balances and writes both, so concurrent transfers on the same account must not interleave. Locking the rows with `SELECT ... FOR UPDATE` makes them queue up, and always locking the lower account id first removes the only way they could deadlock. Optimistic locking (`@Version` plus retry) was not chosen: it is good when conflicts are rare, but here some accounts (EXTERNAL above all) are hot rows touched by almost every deposit and withdrawal, so most attempts would fail at commit and retry; the retry loop also has to be bounded and idempotent. Locks make the behaviour a simple queue that is easy to explain. The cost is lower throughput on hot accounts and a transaction that holds locks while it runs, which is why the transaction contains nothing but the transfer itself.

**Why the clock ticks in microseconds.** The first CI run on Linux failed a test that passed on macOS: a new transfer was returned with a nanosecond timestamp, and the replay of the same request, read back from the database, with a microsecond one. An idempotent replay has to be identical to the original response, so the application clock is truncated to the precision the database stores.

**Why balances are stored and also checkable from entries.** Keeping `balance` on the account makes the no-overdraft check a cheap read under the lock, instead of summing every entry. The ledger entries remain the source of truth: `GET /api/audit/trial-balance` verifies, using aggregate queries only, that per currency all balances sum to 0.00 and total debits equal total credits, and lists any account whose stored balance differs from credits minus debits recomputed from its entries. The report runs at REPEATABLE_READ so that all its queries see one snapshot.

**Why idempotency keys.** Networks time out, so clients retry; without a key a retry of a "timed out" payment could move the money twice. The key is stored on the transfer with a unique constraint, so the database, not application code, has the final word when two identical requests race. The same key with a different body is a client bug and is rejected with 409 rather than guessed at. Failed requests (for example insufficient funds) do not consume the key. Keys are global in this project; in a real system they would be scoped per client.

**Why Flyway plus `ddl-auto=validate`.** The schema is code-reviewed SQL with real constraints (foreign keys, `CHECK amount > 0`, unique keys, the statement index) that are part of the correctness story, not something an ORM generates. Hibernate only checks at startup that the entities match the schema, so a drift fails fast.

## Possible next steps

- Authentication and per-client scoping of accounts and idempotency keys.
- Store a hash of the request body next to the key and expire old keys.
- Database triggers or revoked `UPDATE`/`DELETE` privileges on `ledger_entries` to enforce immutability below the application.
- Multi-currency transfers with exchange rates and fees accounts.
- Outbox table and events for downstream systems; reversals/refunds as compensating transfers.
- Metrics and tracing around lock wait time; a lock timeout mapped to HTTP 503 with `Retry-After`.
- Account creation for new currencies on demand instead of a seeded list.

## About

Built by Yaroslav Yefymovych as a learning project.
