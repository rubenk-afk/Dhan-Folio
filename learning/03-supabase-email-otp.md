# Lesson 3 · From an email code to your own ledger

**What you will build and understand**  
A new user chooses a password, verifies their email with a one-time password (OTP), and sees an empty ledger. Returning users can sign in with their password or a new email code. You will trace both paths through React Native, Spring Boot, Supabase Auth and MySQL.

Allow about 20 minutes for the walkthrough. Use two windows, one for the app and one for the test inbox. Use only fictional details. All examples below refer to the temporary Lesson 3 environment.

## 1. Run the app

1. If Lesson 2 is running, press **Control+C** in its Terminal window. Both lessons use the same web and API ports.
2. Double-click **Start Lesson 3.command** in the project folder. Keep Terminal open. If you extracted the ZIP on another Mac, first follow [the installation guide](../auth/README.md).
3. When you see the local inbox address in Terminal, open [Dhan Folio](http://127.0.0.1:8081) if it did not open automatically.
4. Enter a name such as **Asha**, an address such as **asha@example.invalid**, and a throwaway password with at least eight characters. Do not use a real password.
5. Tap **Send verification code**, then **Open Mailpit**. If your browser blocks the new tab, open [the local inbox](http://127.0.0.1:8025) on your Mac. Check the recipient on the latest message.
6. Enter the six digits in Dhan Folio. Keep any zeros at the beginning. Select **Verify code**.
7. Look for **₹0.00** and **0 active accounts**. You have created a user. You still need to add a bank, cash or wallet account.

**Pause here.** Why does Lesson 2 show ₹6,674.50 while this one starts at zero? Lesson 2 seeds a fictional user with example transactions. Lesson 3 creates a separate user with no financial history. The offline practice book stays separate from both.

## 2. Make one transaction and prove it belongs to you

1. Select **Add account**. Enter **My bank**, an opening balance of **5000**, and choose **Bank**. Save.
2. Select **Expense**, enter **Tea** and **74.50**, and save. The balance should be ₹4,925.50.
3. Sign out. Choose **Sign in with password**, enter the same email and password, and sign in. Check the account name, expense and balance.
4. Sign out. Choose **Sign in with email code**, enter the same address and select **Send sign-in code**. Open the newest message, then verify its code. Look for the same ₹4,925.50.
5. Optional challenge. Sign out, register a different fictional address and verify it. Its dashboard should be empty. Return to Asha’s account to confirm her data is still there.

Signing out ends your current session. **Stopping the launcher discards the entire temporary lesson**, including messages, users and financial records. Finish the exercise before stopping it.

## 3. Understand the four responsibilities

| Part | What it does | Where to look |
| --- | --- | --- |
| React Native | Collects inputs, displays validation feedback, shows the dashboard | [AuthPanel.js](../mobile/AuthPanel.js), [Connected.js](../mobile/Connected.js) |
| Spring Boot | Validates requests, contacts Supabase and checks which local user owns the ledger | [SupabaseAuthController.java](../backend/src/main/java/com/pennypilot/controller/SupabaseAuthController.java) |
| Supabase Auth | Handles the password, generates and checks the email code, returns the verified identity | [SupabaseAuthClient.java](../backend/src/main/java/com/pennypilot/service/SupabaseAuthClient.java) |
| MySQL | Stores the Dhan Folio profile, identity mapping, application sessions, accounts and transactions | [V11 migration](../backend/src/main/resources/db/migration/V11__supabase_identity.sql) |

Mailpit is the test mailbox. The actual Supabase Auth service runs on the Mac. Its temporary PostgreSQL database runs through [PGlite](https://pglite.dev/docs/pglite-socket) using a private Unix socket. The finance application continues using MySQL. You do not need a hosted Supabase project for these exercises.

```text
React Native            Spring Boot             Supabase Auth          Mailpit
     │   name, email, password │                       │                   │
     ├────────────────────────►│   POST /signup        │                   │
     │                         ├──────────────────────►│   send code       │
     │   prompt for code       │◄──────────────────────┤──────────────────►│
     │◄────────────────────────┤                       │                   │
     │   email + code          │                       │                   │
     ├────────────────────────►│   POST /verify        │                   │
     │                         ├──────────────────────►│                   │
     │                         │   GET /user           │                   │
     │                         │◄─────────────────────►│                   │
     │                         │   close Auth session  │                   │
     │                         ├──────────────────────►│                   │
     │                         │   find/create local user in MySQL         │
     │   PennyPilot session    │   open a 15-minute application session    │
     │◄────────────────────────┤                       │                   │
     │   GET /api/dashboard    │                       │                   │
     ├────────────────────────►│   read this user's accounts from MySQL    │
     │◄────────────────────────┤                       │                   │
```

## 4. Trace registration through the code

Open **mobile** in VS Code and **backend/pom.xml** in IntelliJ IDEA. Use Find to locate the identifiers below.

### 4.1 React stores the form values

In [AuthPanel.js](../mobile/AuthPanel.js), find `useState`. A state variable records a value across screen updates. For example, `email` contains what the user typed and `setEmail` updates it. The `mode` variable chooses the signup, password, email-code or original login form. `checking` switches to the code form.

Pressing the button calls `submit()`. The registration branch calls `api.signup(name, address, password)`. When that succeeds the app clears the password field and displays the code screen. The OTP stays a string, so a value such as `012345` retains its first digit. Nothing in the practice SQLite database or local storage receives your password, OTP or application token.

### 4.2 JavaScript sends an HTTP request

Open [api.js](../mobile/api.js). Find `signup` and follow it into `request`. A POST request delivers a JSON body to Spring Boot. The browser labels that body with `Content-Type: application/json`. In this lab the host is the local Mac on port 8092.

```http
POST /api/auth/supabase/signup
Content-Type: application/json

{"name":"Asha","email":"asha@example.invalid","password":"<throwaway password>"}
```

A successful request returns HTTP **204**, meaning the app has no response body to read. That response lets the screen advance. It does not prove anyone has opened the email. At this stage there is no new MySQL profile or financial session.

### 4.3 Spring maps JSON to Java

Open [SupabaseAuthController.java](../backend/src/main/java/com/pennypilot/controller/SupabaseAuthController.java). Read one annotation at a time.

| Java construct | Meaning in this request |
| --- | --- |
| `@RestController` | Spring exposes this class as a web API. |
| `@PostMapping` | Connects a POST URL to a Java method. |
| `record Registration(...)` | Describes the three expected fields. A Java record generates accessor methods such as `input.email()`. |
| `@RequestBody` | Converts the incoming JSON to that record. |
| `@Valid` | Applies constraints such as `@Email`, `@NotBlank` and `@Size` before running the method. |
| Constructor parameters | Spring supplies the auth client and identity service through dependency injection. |

The backend trims and lowercases email addresses. It keeps the password exactly as entered and enforces the existing byte-length limit. Server validation still runs if a different app sends a request without using our form.

### 4.4 Supabase sends the code

In [SupabaseAuthClient.java](../backend/src/main/java/com/pennypilot/service/SupabaseAuthClient.java), find `signup`. Spring’s `RestClient` sends the request to the configured Auth server. This means Spring briefly handles the password in memory. Do not enable request-body logging or log the registration record.

Open [the email template](../auth/templates/code.html). The placeholder `{{ .Token }}` tells Supabase where to put the numeric code. The same template is configured for confirmation and returning email-code sign-in. The local settings give each code ten minutes and allow a resend after 30 seconds. See [Supabase email templates](https://supabase.com/docs/guides/auth/auth-email-templates).

### 4.5 Spring verifies identity

The app submits the email and code to `/api/auth/supabase/verify`. Find `verify` in the controller, then `verifiedUser` in the client.

1. Supabase checks the code with its `/verify` endpoint. The request uses `type` set to `email`.
2. The backend uses the resulting Supabase access token to call `/user`. It checks the canonical UUID, confirmed email, expected address, audience and anonymous flag. A display name is used for presentation only.
3. It closes this temporary Supabase session with local scope and discards the provider credentials. The app receives no Supabase access token or refresh token.
4. Only the verified identity is passed to the MySQL service. The HTTP exchange finishes before the database transaction begins.

This is a server-mediated design. The mobile app calls Spring Boot for both verification and finance. Direct Supabase bearer tokens do not open PennyPilot business endpoints.

## 5. Understand database identity

Open [SupabaseIdentityService.java](../backend/src/main/java/com/pennypilot/service/SupabaseIdentityService.java). Find `signIn`.

Imagine Supabase assigns Asha a long UUID and MySQL assigns her user ID 42. The existing transactions table can keep using 42. Migration V11 adds two fields to the users table, the configured Auth base URL and the Supabase UUID. Together they identify the external login. The database requires both columns together and prevents duplicate pairs.

| Situation | Result |
| --- | --- |
| First valid code, address unused | Create one local profile with an empty ledger and a null local password hash. |
| Returning UUID and Auth URL, same email | Open the same user and ledger. |
| Correct provider password without a local mapping | Require a verified code before the first local profile is created. |
| Address already belongs to a different local identity | Refuse to merge automatically. The existing owner must authorize linking. |
| Second account using another verified email | Create another user with separate accounts. |

The `@Transactional` annotation groups local profile creation and session creation. If a local write fails, both local writes roll back. The remote code may already have been consumed, so a new code may be needed. MySQL cannot reverse a completed Supabase request.

### Existing PennyPilot users

The original password login stays at `/api/auth/login`. In a normal build with an existing database, choose **Original PennyPilot login**, sign in and select **Link Supabase by email code**. The server takes the email from your signed-in profile and sends a code there. Enter the code and select **Confirm link**. Your existing MySQL ID and balances stay in place. You can now sign in by email code. Your original local password is not copied to Supabase.

The temporary Lesson 3 database starts empty, so the original login choice is hidden there. Lesson 2 still demonstrates the original login. Phone-only accounts need a separate verified email flow. Changing the email of a linked account is blocked until coordinated email changes are implemented.

## 6. Follow a protected request

Find [JwtService.java](../backend/src/main/java/com/pennypilot/security/JwtService.java) and [JwtAuthenticationFilter.java](../backend/src/main/java/com/pennypilot/security/JwtAuthenticationFilter.java). JWT means JSON Web Token. It is the signed credential this backend issues after successful authentication.

The token contains the application user ID, session ID and expiry. It lasts 15 minutes. [AuthSessions.java](../backend/src/main/java/com/pennypilot/security/AuthSessions.java) tracks active sessions in MySQL. React Native keeps the token in memory and includes it in the Authorization header when it loads the dashboard.

```http
GET /api/dashboard
Authorization: Bearer <PennyPilot access token>
```

The filter checks the signature, expiration and active session before the controller runs. The [dashboard controller](../backend/src/main/java/com/pennypilot/controller/DashboardController.java) reads the user ID from Spring Security. The app never chooses the owner by typing an ID.

Signing out calls `/api/auth/logout` and removes the application session. Reloading the page clears the in-memory token. A provider-side change alone does not cancel an already issued PennyPilot token, which may remain usable until logout, revocation or expiry. There is no automatic refresh in this lesson.

## 7. Diagnose a problem

| What you see | What to check |
| --- | --- |
| ₹6,674.50 immediately | You opened Lesson 2 or the practice book. Start Lesson 3 and register. |
| No new email | Check the recipient in Mailpit. Returning email-code login requires a registered address. Wait for the resend countdown. |
| 400 | Check email format, password length and the exact six-digit code format. |
| 401 | Wrong password, unconfirmed identity, expired or used code, or expired app session. Check which screen made the request. |
| 409 | Account identity conflict. Use the original login and explicit linking flow where available. |
| 429 | The provider limited requests. Wait before trying again. |
| 503 | Check that Supabase Auth is configured, reachable and requires email confirmation. |
| Cannot reach PennyPilot | Keep the lesson Terminal open. Check ports 8081, 8092 and 8025. |

## 8. Run tests and try a small code change

Keep Lesson 3 running. Open a second Terminal at the project root.

```sh
cd mobile
npm test
node tests/auth-smoke.cjs --resend
```

The second command creates a fictional address, reads the local inbox, waits through the resend interval, checks code rejection and signs in both ways. It creates a ₹250.25 practice account to verify ownership. [Read the full test](../mobile/tests/auth-smoke.cjs).

**Java exercise.** Open [SupabaseIntegrationTests.java](../backend/src/test/java/com/pennypilot/SupabaseIntegrationTests.java). Find the malformed-code assertion. Copy it and change the invalid code to five digits. Predict the status before running the backend suite from the README.

**React exercise.** Find `code.length!==6` in [AuthPanel.js](../mobile/AuthPanel.js). Explain why the backend also checks the code format. Which check runs if someone sends JSON directly to Spring Boot?

<details>
<summary>Check your answers</summary>

Five digits should return HTTP 400 because the Java record requires exactly six digits. A well-formed but incorrect code reaches Supabase and should return 401. The disabled button helps the person typing. Spring’s validation still runs for a direct HTTP request.

</details>

Stop the lesson with **Control+C**. The [setup and hosting guide](../auth/README.md) explains how to use a separately configured Supabase project when you want to move beyond the temporary inbox.
