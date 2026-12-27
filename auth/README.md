# Supabase Auth setup

## A. On the Mac where the lesson was created

Open **Start Lesson 3.command** in Finder. This workspace already has the binaries and dependencies. If you prefer Terminal, run `./"Start Lesson 3.command"` from the Dhan-Folio folder.

Open [the app](http://127.0.0.1:8081) and [Mailpit](http://127.0.0.1:8025). Both work only while the launcher runs. Follow the [step-by-step lesson](../learning/03-supabase-email-otp.md). Use a fictional example.invalid address and a disposable password. Anyone with access to the local inbox can read the codes. Stop with **Control+C** when finished.

## B. From the source ZIP on another Apple Silicon Mac

1. Install Java 21, Node.js with npm, Python 3 and Docker Desktop. Start Docker Desktop, or point LESSON_MYSQL_HOME to an existing compatible native MySQL distribution containing bin/mysql and bin/mysqld. The launcher always initializes its own database.
2. Unzip the project. Open a Terminal inside the Dhan-Folio directory.
3. Run the following once. The helper fetches pinned [Supabase Auth](https://github.com/supabase/auth/releases/tag/v2.200.0) and [Mailpit](https://github.com/axllent/mailpit/releases/tag/v1.35.1) releases. It verifies their SHA-256 digests before extracting them inside auth/.tools. The first launch also installs locked npm dependencies and resolves Maven dependencies.

```sh
python3 auth/setup-mac.py
./"Start Lesson 3.command"
```

The kit targets Apple Silicon. On a different platform use compatible binaries in a directory named by LESSON_AUTH_HOME containing auth, migrations/ and mailpit. The Python launcher expects a Unix socket and /tmp. The Mac launcher uses /usr/libexec/java_home. Other systems have not been tested.

The launcher binds the web preview, Spring Boot and Mailpit to 127.0.0.1 on 8081, 8092 and 8025 respectively. Supabase Auth, the email-template server, SMTP and MySQL use temporary loopback ports. The Auth database uses a private [PGlite socket](https://pglite.dev/docs/pglite-socket). This is a disposable, single-user setup. It does not include Supabase Studio, Storage or other Supabase services.

## C. Optional hosted Supabase project

These instructions are for a separate development deployment with its own MySQL database. **The local launcher deliberately ignores hosted Supabase settings.** It cannot send mail to your personal inbox.

1. In a development project enable the email provider, allow new signups and turn on **Confirm email**. Set OTP length to **6**, expiry to **600 seconds** and an email resend interval matching the UI, or adjust the UI countdown for the actual project. Review [password authentication](https://supabase.com/docs/guides/auth/passwords) and [rate limits](https://supabase.com/docs/guides/auth/rate-limits).
2. In Auth email templates, put the contents of [code.html](templates/code.html) into **Confirm signup** and **Magic Link**. Give the messages clear subjects such as “Confirm your Dhan Folio email” and “Your Dhan Folio sign-in code”. Both use `{{ .Token }}`. The first confirms a signup. The other handles a returning user’s code. See [email templates](https://supabase.com/docs/guides/auth/auth-email-templates) and [email OTP](https://supabase.com/docs/guides/auth/auth-email-passwordless).
3. Check delivery with an authorized test address. The [default hosted mail service](https://supabase.com/docs/guides/auth/auth-smtp) restricts recipients to project team addresses. Configure a verified SMTP sender before opening registration to other addresses.
4. In the backend environment set `SUPABASE_AUTH_URL` to `https://YOUR-PROJECT-REF.supabase.co/auth/v1` and `SUPABASE_PUBLISHABLE_KEY` to the project's `sb_publishable_...` key. Use the [publishable key](https://supabase.com/docs/guides/getting-started/api-keys). The integration rejects secret and service-role keys. Keep the configured base URL stable because it forms part of the identity mapping.
5. Follow the [backend migration procedure](../backend/README.md) with a separate database. For an up-to-date V10 schema, review V11 on a restored copy and migrate to V11 before starting this version. Never reapply V1 to an existing database. Existing accounts receive null Supabase columns and keep their current identities. Runtime needs DB_URL, DB_USERNAME, DB_PASSWORD and a strong separate JWT_SECRET. Keep APP_FIXTURES_UNVERIFIED_REGISTRATION unset. The authenticated API and UI should use HTTPS.
6. Start the configured Spring Boot app independently of the lesson script. Build the mobile client with EXPO_PUBLIC_API_URL set to the Spring Boot origin without a trailing slash. Leave EXPO_PUBLIC_LESSON unset. Only the backend talks to Supabase. For a browser deployment configure CORS for the exact frontend origin. The local lesson switch APP_LESSON_WEB only allows local web previews.
7. Verify signup, a new email code, password login, account isolation and logout in staging. To connect an existing user, sign in through **Original PennyPilot login**, choose **Link Supabase by email code** and verify the new code. Linking can create a passwordless Supabase identity for the original address. The inherited password remains valid only on the original login path.

### Endpoint reference

All paths below use POST. The app submits JSON. A successful verification or login returns `accessToken` and `tokenType`. The access token is issued by PennyPilot.

| Spring route | JSON fields | Behavior |
| --- | --- | --- |
| `/api/auth/supabase/signup` | name, email, password | Registers at Supabase and requests a confirmation code. |
| `/api/auth/supabase/resend` | email | Reissues the signup confirmation. |
| `/api/auth/supabase/otp` | email | Requests a returning user code with automatic signup disabled. |
| `/api/auth/supabase/verify` | email, code | Checks the code and creates or finds the MySQL identity. |
| `/api/auth/supabase/login` | email, password | Opens a previously mapped user’s ledger. |
| `/api/profile/supabase/start` | empty object, PennyPilot bearer token | Sends a code to the authenticated user’s stored email. |
| `/api/profile/supabase/link` | code, PennyPilot bearer token | Binds the verified identity to that user. |
| `/api/auth/logout` | empty object, PennyPilot bearer token | Invalidates the current application session. |

### Deployment boundaries

- Use HTTPS end to end. Exclude passwords, codes, authentication headers and provider responses from logs, tracing, analytics and crash reports. The backend processes the submitted password transiently.
- Apply per-client and per-destination abuse controls before public exposure. Provider limits may see the Spring server’s address when many clients share it. The UI countdown is only a convenience. Test mail delivery, throttling and account recovery separately.
- A Supabase session is used briefly to read the [verified Auth user](https://supabase.com/docs/reference/javascript/auth-getuser), then closed with local scope. The independent PennyPilot session expires after 15 minutes. Hosted account deletion, credential rotation and provider revocation do not automatically invalidate active PennyPilot sessions. Coordinate those events before real use.
- Email OTP at registration and optional passwordless sign-in are implemented. Mandatory extra checks on new devices, Supabase password recovery, coordinated email changes, persistent mobile sessions and biometric protection are future work. The old Twilio password recovery route cannot reset a Supabase password.

The local flow and simulated hosted URL prefix have been tested. No hosted project was modified, and public email delivery is unverified.
