# Performance and scale verification — 2 December 2026

## What changed

The principal problem was repeated database queries and eager entity loading.
Listing 212 students executed 213 SQL statements, including related academic
records. Some lists also loaded stored photo bytes despite only needing names
and status. Increasing the connection pool would have amplified this workload.

`TransportReadService` now selects scalar response fields in bulk. Searches run
against the complete authorized dataset. Password hashes and photo bytes are
excluded from these list queries. Photos remain available through authorized
photo endpoints. Bus occupancy counts students and faculty in grouped queries.
Historical fees, passes, payments and student views enforce academic-year bus
assignment scopes. Historical names, roll numbers and route details use snapshots.

Dashboards use database aggregates. A student's complete history uses seven
collection queries, independent of the number of academic years. History and
dashboard aggregate transactions retain a consistent read; single-statement
lists do not start unnecessary transactions. Mutating operations retain their
transactions and capacity locks.

The shared frontend table keeps all matching records on one page and renders
only rows near the visible scroll position for lists larger than 150 records.
Search and exports operate on the complete dataset. Pages load independently
through route code splitting; the main JS bundle fell from roughly 602 KB to
247 KB before compression. Applications no longer wait for bus metadata before
showing their records. Search is debounced on student/application endpoints and
stale requests are cancelled or ignored on the updated list screens.

## Measured comparison against the existing Aiven database

Same application paths before and after, invoked from a local diagnostic JVM
against Aiven using read-only connections. No production migration or data write
was performed. Times include database/network calls, but exclude Render HTTP,
browser rendering, cold starts and login. These are individual observations,
not percentile guarantees or a benchmark of the deployed release.

| Read operation | Before | After |
| --- | ---: | ---: |
| Admin students, 212 records | 16,003 ms | 121 ms |
| Student search, no match | 16,800 ms | 91 ms |
| Admin buses | 3,940 ms | 134 ms |
| Admin dashboard | 17,626 ms | 701 ms |
| Admin applications, selected year | 1,063 ms | 82 ms |
| Admin fees, selected year | 25,768 ms | 94 ms |
| Admin passes, selected year | 6,296 ms | 88 ms |
| Admin payments, all years | 8,169 ms | 80 ms |
| Student dashboard | 4,162 ms | 105 ms |
| Student bus options | 8,042 ms | 158 ms |
| Incharge students, selected bus/year | 2,180 ms | 97 ms |
| Student history, two years | 1,797 ms | 925 ms |

The new JDBC reads do not appear in Hibernate's statement counter. The isolated
test wraps the datasource to count JDBC statements: a student list uses one
statement and the admin dashboard uses four, regardless of student count.

## Security and resource controls

- API access tokens require `purpose=ACCESS`. Login/registration OTP challenge
  tokens cannot authenticate API requests. Role, account ID and current enabled
  status are checked against a small identity projection on each request.
- Existing access tokens issued before this change require users to sign in again.
- OTP delivery no longer holds a database transaction while waiting for the mail
  provider. Verification requires successful delivery, checks expiry and attempts,
  and consumes a code once. Resend refreshes the short-lived login challenge and
  preserves provider/rate-limit errors rather than reporting token expiry.
- Database pool defaults: eight connections per application instance, two idle,
  five-second acquisition timeout. JDBC read queries have a 15-second deadline.
  HTTP threads/queue and outbound email/payment timeouts are bounded. Pool size
  is based on concurrent database work, not registered accounts.
- Transient database overload returns HTTP 503 with `Retry-After`, including
  during identity lookup. Slow API logs include request ID, elapsed time and
  pool active/waiting counts without bodies, tokens or query parameters.
- JSON compression is enabled. Dependency audit reported no known findings
  after the frontend dependency updates. This is not a security certification.
- Login failure tracking now expires entries and bounds memory. It remains
  process-local; use a shared limiter/edge rate limiting before multiple replicas.

## Repeatable verification

Final verification on this change: 34 backend tests passed with zero failures,
errors or skips; the saved Playwright browser test passed for both 8,000-record
pages; the frontend production build passed; `npm audit` reported zero known
vulnerabilities. The local 48-request/12-worker read test completed in 96 ms in
the final run. Local timings do not represent production network or hosting.

The opt-in backend scale suite refuses a database URL that does not contain
`127.0.0.1:13307/`. Use an isolated MySQL server with an empty, migrated application
schema, separate from development and production. Generate synthetic data with:

```powershell
python scripts/generate_scale_fixture.py > tmp/performance-synthetic-8000.sql
```

Import that file only into the isolated server. It creates 8,000 students,
160 buses/incharges, two academic years and linked applications, allocations,
fees, payments and passes. The first 500 photo BLOBs are synthetic payloads for
query testing, not usable portraits. The HTTP tests set passwords for three test
accounts, mock email delivery and make no calls to real payment/email providers.

From `backend`, set the local test credentials in the following command:

```powershell
$env:BTMS_SCALE_TEST='true'
./mvnw.cmd clean test '-Dspring.config.import=optional:file:./target/absent-test-env.properties' '-Dspring.datasource.url=jdbc:mysql://127.0.0.1:13307/lbrcebtms?sslMode=REQUIRED' '-Dspring.datasource.username=root' '-Dspring.datasource.password=YOUR_LOCAL_TEST_PASSWORD' '-Dspring.flyway.enabled=false' '-Dbtms.seed.enabled=false'
Remove-Item Env:BTMS_SCALE_TEST
```

The suite checks full-record and late-match searches, historical snapshots,
per-year incharge authorization, dashboard query counts, 48 reads using 12
workers, HTTP role separation, OTP login/resend/replay and competing student/
faculty assignments to the last available seat. It does not exercise live
Razorpay checkout, production email delivery or 8,000 simultaneous users.

From `frontend`, run `npm ci`, `npm run build`, `npm audit` and `npm run test:ui`.
The browser test uses Chrome, intercepts APIs with synthetic responses and checks
8,000-row scrolling/search on students and applications with bounded DOM rows.
No production login is used.

## Deployment and capacity limits

This change has not been deployed by the optimization task. Before deployment,
back up the database and test migration `V9` on a restored staging copy. It only
adds indexes; it does not delete records. Keep Flyway history and schema validation.

Use `render.yaml`'s pool/timeout defaults and check existing environment overrides.
Set production JWT/OTP secrets, correct DB TLS settings and external service keys.
Set `PUBLIC_BASE_URL` to the deployed origin, or allow `RENDER_EXTERNAL_URL` to
provide it. Remove obsolete explicit pass verification URL overrides when moving
hosts. Production seed data must stay disabled. Roll out once checks pass, then
retest the deployed roles and measure response percentiles, errors, CPU, memory
and database waits during a staging workload matching actual college peak use.

The measured database connection limit was 46. Budget all replicas, workers,
administrative tools and other applications within that limit with headroom.
Do not configure thousands of database connections for thousands of users.
An 8,000-student dataset is not proof of 8,000 simultaneous sessions. Hosting
sleep/cold starts, CPU/RAM limits, database region and provider outages remain
operational constraints. Continuous availability requires suitable hosting,
monitoring, tested backups and a realistic concurrency/load test before launch.
