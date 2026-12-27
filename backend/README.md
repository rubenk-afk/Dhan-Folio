# PennyPilot backend

Spring Boot 4.1.2, Java 21, Maven, MySQL 8.4. The API records personal accounts and transactions, refunds, shared expenses and group settlements, and user-reviewed UPI notification captures. UPI capture does **not** initiate a bank transfer or prove a notification came from a bank. Group settlements record an agreed repayment in the ledger; they do not move money.

## Local verification

Install Java 21, Docker, and, for the API collection, Newman. Run from the repository root:

```sh
JAVA_HOME=/path/to/java-21 python3 scripts/verify-isolated.py --postman
```

The script creates a uniquely named MySQL 8.4 container with a temporary filesystem and random credentials, exposes it only on a random loopback port, runs `./mvnw verify`, runs the bundled Newman collection on a loopback app, then removes only the container it created. It refuses to use a preexisting `DB_URL`, `TEST_DB_URL`, `JWT_SECRET`, or Spring database setting from the shell. Without Newman, omit `--postman`. Keep `target/readiness/server.log` private because runtime logs may include local details. The Maven test base independently requires an explicit loopback `TEST_DB_URL` whose database name is exactly `pennypilot_test`; a plain `./mvnw test` without it fails closed.

The test suite includes financial rollback and concurrency, refund limits, transaction/refund and settlement retries, group ledger races, UPI duplicate review and batch rollback, JWT and cross-user HTTP access, and database constraints. The copy of the Postman collection under `postman/` wraps each test script in a local scope so Newman can run all original assertions. The original collection was not changed.

## Runtime configuration

Set `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and a random 32-byte base64 `JWT_SECRET` through your secret manager. Never put them in source, a committed `.env`, an image layer, or a command line. Runtime uses `spring.jpa.hibernate.ddl-auto=validate`, disables Open Session in View, limits the connection pool, and leaves Flyway disabled. `/actuator/health`, `/actuator/health/liveness`, and `/actuator/health/readiness` expose status only; readiness includes a database check. Business routes require a JWT. The email login and verification routes accept unauthenticated requests. Serve the app behind HTTPS; use a database account limited to application data access. The included Dockerfile runs as a numeric non-root user; pin its base image digest in the deployment pipeline.

`clientRequestId` is an optional UUID on `POST /api/transactions` and `POST /api/transactions/{id}/refunds`. Clients should generate it once per user action and reuse it on retries. The same request returns the original ID and has no second balance effect; reuse with different details returns 409. Requests without a key retain the existing API behavior and cannot be made safe against network retries. For UPI review, missing `allowPotentialDuplicate` defaults to `false`.

## Supabase email verification

See the [Lesson 3 guide](../learning/03-supabase-email-otp.md) and [Auth configuration](../auth/README.md). V11 adds a unique Supabase issuer and user UUID pair to each linked user. Apply V11 before running this code. When SUPABASE_AUTH_URL is absent, provider routes return 503. Hosted projects also require SUPABASE_PUBLISHABLE_KEY. The original login and verification endpoints remain available independently.

## Original Dhan Folio account verification

Email signup sends a code to the entered email. Phone signup and phone sign-in send an SMS to the entered number. The backend uses Twilio Verify for delivery and code validation. After approval it creates the selected account or signs in the existing phone account, then issues the usual JWT. Existing email/password accounts still use `POST /api/auth/login`. Phone and email signup create distinct accounts.

- Create a Twilio Verify service with six-digit codes and configure its SendGrid email integration with a verified sender. Enable SMS delivery for the countries you serve and enable Fraud Guard.
- Create a Verify Service Rate Limit named `end_user_ip_address` and give it a bucket. The backend sends the direct connection's source address. If the application is behind a reverse proxy, apply per-client limits at the trusted ingress as well.
- Set `TWILIO_VERIFY_SERVICE_SID`, `TWILIO_VERIFY_API_KEY_SID`, and `TWILIO_VERIFY_API_KEY_SECRET` in the backend's secret configuration and apply the reviewed V4 migration before deploying this build. With no provider configuration the verification endpoints return 503.
- Smoke-test email signup, SMS signup, and phone sign-in on destinations you control. The isolated regression runner enables the old unverified `POST /api/users` route only for Postman fixtures. Leave `APP_FIXTURES_UNVERIFIED_REGISTRATION` unset in application deployments.

## Controlled migrations

`V1` is the complete schema captured from an **isolated test database**. `V2` adds financial constraints, request keys, and indexes. `V3` enforces one confirmed UPI reference per user and valid confirmation links. `V4` adds verified phone identities. `V5` adds private receipt attachments. `V6` stores shared expense categories and split methods. `V7` adds transaction dates, merchants, notes, and payment sources. `V8` adds revocable sessions. `V9` adds Google identities and one-time challenges. `V10` adds account metadata and reconciliation history. `V11` adds Supabase identity mapping. The test suite applies the migrations to an empty `pennypilot_test` database and validates Hibernate mappings. Runtime never applies them automatically.

V7 backfills historical transaction dates from their recorded timestamps. V10 leaves historical opening balances and creation dates unknown. Applying V8 requires users with tokens issued before the upgrade to sign in again.

For a **new, empty** database, run the application once with the `migrate` profile, supplying `MIGRATION_DB_URL`, `MIGRATION_DB_USERNAME`, and `MIGRATION_DB_PASSWORD` for a separate schema owner. Check `flyway_schema_history` and a `validate` startup before routing traffic. Do not set `baseline-on-migrate=true` or run `flyway clean`.

For an **existing** database, stop writes, take and restore-test an encrypted backup, compare its actual schema and data to `V1`, check for invalid balances, duplicate IDs, duplicate confirmed references, missing links, and invalid amounts, and trial the upgrade on a restored copy. Only then choose a reviewed Flyway baseline and forward migration for that schema. Applying `V1` directly to an existing database will fail, and baselining it blindly would skip changes.

The local PennyPilot backup rehearsal verified an explicit V1 baseline followed by V2 and V3. All 75 existing rows across 13 tables matched before and after migration, and the upgraded schema matched a fresh V3 database. This verification used an isolated restore of the main database. Any cutover of the main database requires owner approval.

## Deployment and Android handoff

Before calling the backend production ready, validate a restored backup and a migration rehearsal for the real database, rotate any credentials that appear in existing Git history, confirm TLS/ingress, secret delivery, monitoring, recovery procedures, and load behavior. The core integration suite is substantial but does not cover every endpoint or full operational load. The Android app works with bearer authentication, request IDs, UPI capture and review, and Android notification permissions. An isolated Android emulator run exercises the API. Test the receipt camera, biometric app lock, QR handoff, and supported payment notification formats on physical devices. Payment observations remain provisional until review.

Build Android release variants with `-PdhanFolioApiBaseUrl=https://your-api.example` and your release signing configuration. For Google sign-in, register the Android package and signing fingerprint and set `GOOGLE_OAUTH_CLIENT_ID` for the backend and `-PdhanFolioGoogleClientId` for Android to the same Google OAuth web client ID. Google linking requires an authenticated session and an email matching the existing Dhan Folio account. Google accounts are identified by their verified subject on subsequent sign-ins. Email password recovery uses the configured Twilio Verify email channel and ends existing sessions.
