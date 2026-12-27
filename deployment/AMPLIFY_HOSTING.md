# Dhan Folio: prepare Amplify Hosting

Status: configuration and local builds only. No AWS resources, repository connection, DNS changes or deployment have been made. The existing Expo app, Spring Boot/MySQL backend, Supabase authentication and local/USB launchers remain the application.

## 1. Understand the three services

Amplify Hosting serves the exported HTML, JavaScript, fonts and offline worker. It does not run this Java backend or MySQL. A separate HTTPS Spring service continues to own financial data, sessions, authorization and recurring jobs. MySQL remains private to that service. Supabase continues to handle email verification and identity. No Amplify Auth, new database, `aws-amplify` client library or backend provisioning is needed.

The configuration assumes the repository root is this `Dhan-Folio` folder, with `amplify.yml` beside `mobile/`. Its existing Git directory currently has no tracked files or commits; publishing a repository still requires a deliberate source review.

## 2. Build locally first

From `mobile/`, run:

```sh
npm ci
EXPO_PUBLIC_API_URL=https://api.example.invalid npm run build:hosting
```

The example is a deliberately nonexistent backend. Replace it with the approved API origin before a real deployment. The build requires an explicit HTTPS DNS origin, with no `/api`, credentials, query or fragment. `api.js` adds API paths. Missing/HTTP/localhost values fail before export. The local lesson launchers retain their localhost default.

`build-hosting.cjs` passes an explicit environment allowlist to Expo, disables dotenv loading and telemetry, exports Lesson 11, hides local test-inbox guidance, and adds the existing offline worker to `mobile/dist`. Only the approved public API URL, Lesson 11 and hosted flag are passed as public application configuration. Never put passwords, JWT signing keys, Supabase service-role keys, AWS credentials, database URLs or financial exports in `EXPO_PUBLIC_*`: web bundles are public. See [Expo web publishing](https://docs.expo.dev/guides/publishing-websites/) and [Amplify environment variables](https://docs.aws.amazon.com/amplify/hosting/userguide/environment-variables.html).

Serve `mobile/dist` with a static HTTP server and open its `/` entry point. The offline worker caches listed app assets only, never API responses. Private offline ledger storage continues to use the existing application controls; a static hosting provider is not a backup for that data.

## 3. Hosting settings prepared

| Setting | Value |
| --- | --- |
| Repository root | This Dhan-Folio folder |
| Build specification | `amplify.yml` at repository root |
| App root | `mobile` |
| `AMPLIFY_MONOREPO_APP_ROOT` | `mobile` |
| `EXPO_PUBLIC_API_URL` | Approved HTTPS backend origin |
| Build | Node 22, `npm ci`, `npm run build:hosting` |
| Artifact directory | `mobile/dist` (`dist` relative to app root) |
| Artifact files | `**/*` |

These paths follow AWS's [monorepo configuration](https://docs.aws.amazon.com/amplify/hosting/userguide/monorepo-configuration.html) and [build specification rules](https://docs.aws.amazon.com/amplify/hosting/userguide/yml-specification-syntax.html). Node 22 installs the latest available 22.x; dependency installation remains locked by `package-lock.json`.

There is no SPA catchall rewrite: the current five-tab app uses component state at `/`, rather than browser pathname routes. Missing assets must continue to return errors. Add a restricted HTML navigation rewrite only if actual deep-link routes are introduced; see [AWS rewrite examples](https://docs.aws.amazon.com/amplify/hosting/userguide/redirect-rewrite-examples.html). Never rewrite backend API calls to frontend HTML.

## 4. Backend HTTPS, CORS and persistent sign-in

Use same-site HTTPS domains such as `app.example.com` for Hosting and `api.example.com` for Spring. The existing refresh cookie is HttpOnly, Secure in production, and SameSite=Strict. A default `amplifyapp.com` frontend and an unrelated API domain are cross-site: CORS alone will not restore that refresh cookie. Keep the current cookie protections and use the same-site custom-domain plan. This is an implementation constraint, not a verified deployed setup. See [SameSite cookie behavior](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers/Set-Cookie).

Set these on the backend, through its secret/configuration service:

```text
APP_LESSON_WEB=false
APP_AUTH_PERSISTENT=true
APP_WEB_ORIGINS=https://app.example.com
```

`APP_WEB_ORIGINS` is a comma-separated allowlist of exact HTTPS frontend origins, without a trailing slash. `WebOrigins.java` rejects paths, credentials and wildcards. The existing localhost origins are included only when the lesson-web flag is true. The CORS configuration accepts credentials and the application's existing headers and routes. It does not grant API authorization: existing session and ownership checks still apply.

Configure the existing production Supabase provider URL, provider credentials and email delivery on Spring, using `auth/README.md`. Do not ship the local Auth/PGlite/Mailpit fixture, `.lesson4`, keys or database files. Configure any Supabase redirect URLs only for the approved app domain if using redirect flows; the existing email-code flow remains in the app. Test email verification, password and OTP sign-in, refresh after reload, sign-out and offline access expiry on the actual HTTPS domains before opening access.

Terminate public HTTPS with a valid certificate and ensure the application receives the correct forwarded scheme from a trusted proxy. Keep MySQL inaccessible from the public internet; allow only the backend's approved network identity. Use server-verified TLS for remote MySQL connections (for Connector/J, configure trusted certificates and `sslMode=VERIFY_IDENTITY`). Keep database/provider/session secrets only in backend configuration with limited access. The existing recurring scheduler requires a running JVM; choose a backend service that supports its required uptime and verify locking when scaling instances.

## 5. Backups and rollback

Before production migrations, take an encrypted MySQL backup, set retention and a restore target, and test restoration. Plan point-in-time recovery where available. Back up Supabase identity separately according to the selected provider plan; a financial database backup alone does not restore authentication. See [RDS backup and recovery](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/CHAP_CommonTasks.BackupRestore.html) if RDS is selected.

A previous frontend artifact can be redeployed independently. It does not roll back a database migration. Review Flyway compatibility before combining frontend rollback with a changed schema. Preserve a source snapshot without secrets and record the selected build's configuration. The pre-change `Dhan-Folio-Lesson-11.zip` and existing Android preview APK have been retained outside this source folder.

## 6. Proposed approval scope and costs

No budget estimate is approved yet. Confirm the AWS account, region, product pricing, domain ownership, backend provider, expected traffic, build frequency, retention and access scope before creating anything. AWS's current [Amplify pricing](https://aws.amazon.com/amplify/pricing/) includes offerings beyond standalone Hosting; use the actual Hosting quote for this architecture, not a bundled Auth/database assumption or an assumed free tier.

Budget for Hosting build time, stored artifacts and delivered traffic. Separately quote Java compute, MySQL instance/storage/backups, logs, DNS/domain, email delivery, and any load balancer, public IPv4, egress or NAT used by the chosen topology. Check Supabase plan limits and charges separately. Credits and free allowances depend on eligibility and do not guarantee zero cost.

For standalone [Amplify Hosting pricing](https://aws.amazon.com/amplify/amplifyhosting/), AWS currently lists the standard build instance at USD 0.01/minute, stored CDN data at USD 0.023/GB-month and delivered data at USD 0.15/GB, before applicable Free Tier allowances. A worked example of five 20-minute builds, 1 GB-month of storage and 5 GB delivered is about **USD 1.77 for the frontend for that month** before allowances, taxes and other services. This is an illustrative assumption, not a quoted invoice or a backend estimate. AWS lists possible 12-month allowances of 1,000 build minutes, 5 GB storage and 15 GB transfer for eligible accounts; eligibility and remaining allowance require account review. A [monthly AWS Budget](https://docs.aws.amazon.com/cost-management/latest/userguide/budgets-managing-costs.html) can send alerts but is not a hard spending cap.

Suggested first approval: frontend-only staging Hosting, an agreed USD 5/month alert threshold, limited builds, no automatic branch previews, and fictional test data. This is a proposed spending alert, not a service estimate or a hard spending cap. Backend/database infrastructure needs its own itemized quote and approval before creation. If a provider's minimum cost exceeds the approved amount, stop before provisioning.

Access proposal: only the explicitly selected repository/branch for the Hosting build; only approved subdomain records for DNS; no financial database access from Hosting; no production data in build artifacts or previews. Avoid broad administrator access and keep secrets out of repository build settings. Confirm the actual IAM/service-role permissions at deployment time.

## 7. Deployment sequence after approval

1. Review the source and ignore rules, remove secrets and generated/private data, create a deliberate initial commit, and approve exactly which repository/branch may be connected. The ZIP is a source snapshot, not an instruction to upload everything on disk.
2. Approve an itemized backend/database cost and access plan. Provision or configure the approved existing backend, private database, secrets, HTTPS and backups. Run migrations and validate restore readiness using fictional staging data.
3. Approve frontend Hosting costs and access. Create only the agreed Hosting app; configure the selected repository root, monorepo environment variable, HTTPS API origin and build spec above. Disable unapproved branch previews and automatic broad publishing.
4. Configure the approved same-site frontend/API domains and certificates, then set exact backend CORS origins. Do not weaken refresh cookies to make an unrelated preview domain work.
5. Build and inspect the exported artifact, then deploy only to the approved staging destination. Verify `/`, asset errors, appearance persistence, email OTP, reload refresh, sign-out, profile, accounts, reports, offline queue/reconnect and recurring reminders. Native SMS detection and native reminders need device testing independently of Hosting.
6. Review observed cost and test results. Ask for the agreed production rollout approval before exposing production financial data. Configure alerts, monitoring, backups and rollback ownership.

## Local verification and limits

21 JavaScript tests and 91 backend tests passed, including URL/CORS validation and appearance token contrast. Production web export passed using `https://api.example.invalid`; no sentinel secret appeared in its artifacts. Browser checks covered light/dark appearance, reload persistence, System following emulated light/dark changes, and practice-ledger navigation through the web entry point. Android/iOS JavaScript export is recorded in the accompanying appearance guide.

No real AWS account, production DNS/HTTPS endpoint, hosted Supabase email delivery, cross-origin refresh-cookie round trip, deployed cost, repository permissions or production database restore has been verified. Those require the approved staging environment. No deployment has occurred.
