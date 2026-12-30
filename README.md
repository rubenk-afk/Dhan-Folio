# Dhan Folio · Lesson 11

[Home spending summary](learning/22-home-spending-summary.md) follows the selected cash or personal-share preference using the monthly report.

[Start with the local preview handoff](learning/local-handoff.md). Use fictional data; device and hosted checks are still pending.
[Personal-use launch and recovery checklist](learning/personal-use-handoff.md) covers the current saved lesson, encrypted backup and Android update.

[Partial group repayment from recorded cash](learning/21-partial-reimbursement-cash.md) explains the latest shared-expense workflow.
[Allocate one cash entry across repayments](learning/25-group-cash-allocation.md) walks through the reviewed multi-settlement classification.

[Reviewed statement row posting](learning/statement-import.md) explains server review, row selection, duplicate protection and atomic posting.

[Local account deletion and privacy review](learning/account-deletion.md) explains the read-only impact preview, confirmation, local erasure and limits.

[Manual currency transfer walkthrough](learning/18-currency-transfers.md) explains account currencies, exact amounts, rates, fees and report limits.

[Loans and savings goals walkthrough](learning/17-loans-and-savings-goals.md) explains principal movements, repayments and account-based goal progress.
[Loan history corrections](learning/23-loan-history-corrections.md) explains reviewed reversals of earlier repayment and interest entries.
[Reviewed foreign refunds](learning/24-foreign-refunds.md) explains native account credits and original purchase reporting values.

[Correct a mistaken loan opening](learning/26-loan-opening-correction.md) explains the reviewed cancellation when no later loan entries exist.

[Select and review a statement CSV file](learning/27-csv-file-selection.md) explains bounded local file selection, explicit column mapping and the separate posting confirmation.

[Review a signed-amount statement](learning/29-signed-statement-amounts.md) explains explicit sign direction and debit/credit preview.

[Review a direction-marked statement](learning/30-direction-marked-statements.md) explains explicit amount and DR/CR column mapping.

[Correct an upcoming recurring plan](learning/31-recurring-plan-correction.md) explains paused, revision-checked edits before any occurrence history. [Replace a recurring plan with history](learning/32-recurring-plan-successor.md) explains the reviewed successor flow.

[Select an encrypted backup file on Android](learning/28-backup-file-restore.md) explains the guarded local preview and restore confirmation.

[Personal cost and statement comparison walkthrough](learning/16-personal-cost-and-csv.md) explains purchase-month share reporting, CSV paste review and ledger export.

[Budget rollover and forecast walkthrough](learning/15-budget-rollover.md) covers custom dates, planned expenses and historical refunds.

[Offline transaction correction walkthrough](learning/14-offline-corrections.md) explains saved edits, trash, restore, conflict review and sign-in safeguards.

[Connected transaction corrections and 30-day trash](learning/13-transaction-corrections.md) are now available for unlinked manual entries.

[See what is complete and what remains](learning/completion-matrix.md).

The Android Pay tab now has a guarded QR scanner and external UPI handoff. [Follow the cancel-only payment walkthrough](learning/12-upi-handoff.md).

Light, Dark and System appearance are now available in Profile → Settings. [Follow the appearance walkthrough](learning/appearance.md).

Static Expo web hosting is prepared, with no cloud deployment performed. [Read the Amplify Hosting setup, costs and approval scope](deployment/AMPLIFY_HOSTING.md).

The current signed ARM64 preview preserves the prior APK. [Install or rebuild the Android preview](learning/android-preview.md).

Open **Start Lesson 11.command** and choose **Insights → Recurring transactions and reminders**. [Follow Lesson 11 and locate the source files](learning/11-recurring-transactions-and-reminders.md).

## Lesson 10 · Offline transactions

Open **Start Lesson 10.command** to save new transactions offline and sync them to PennyPilot. [Follow Lesson 10 step by step](learning/10-offline-transactions-and-sync.md).

## Lesson 9 · UPI detection and review

Open **Start Lesson 9.command** to preview the five-tab layout and review fictional duplicate alerts. The Android local module adds opt-in SMS and Google Pay notification detection. [Follow Lesson 9 step by step](learning/09-upi-detection-and-review.md).

## Lesson 8 · Shared expenses

Open **Start Lesson 8.command** to split a bill and record repayments. [Follow Lesson 8 step by step](learning/08-shared-expenses-and-settlements.md).

## Lesson 7 · Monthly reports

Open **Start Lesson 7.command** to review spending and export a monthly report. [Follow Lesson 7 step by step](learning/07-spending-and-reports.md).

## Lesson 6 · Categories and budgets

Open **Start Lesson 6.command** to categorize a purchase and check its monthly budget. [Follow Lesson 6 step by step](learning/06-categories-and-budgets.md).

## Lesson 5 · Accounts and transactions

Open **Start Lesson 5.command** to use your Lesson 4 ledger. [Follow the account and transaction exercise](learning/05-accounts-and-transactions.md).

## Lesson 4 · Profiles and persistent sign-in

Open **Start Lesson 4.command**, create a fictional account and confirm its email code. Set up your bank and cash balances, edit your profile, then reopen the app to try a saved session. [Follow Lesson 4 step by step](learning/04-profiles-and-sessions.md).

## Lesson 3 · Supabase and email OTP

**[Follow the step-by-step Supabase and email OTP lesson](learning/03-supabase-email-otp.md)**

1. Double-click **Start Lesson 3.command** in this folder. If you extracted the source ZIP elsewhere, use [the Mac setup steps](auth/README.md) first. Run only one lesson at a time.
2. Register at [Dhan Folio](http://127.0.0.1:8081) with a fictional address such as asha@example.invalid and a throwaway password of at least eight characters.
3. Select **Open Mailpit** to find the newest six-digit code in the [local inbox](http://127.0.0.1:8025). Enter the code and select **Verify code**.
4. Add a bank account, sign out and try both password and email-code sign-in. Your ledger is available until you stop the launcher with **Control+C**. Stopping discards the lesson users, emails and financial data.

Spring Boot now uses Supabase Auth for registration, verification and returning sign-in. The existing PennyPilot session system and MySQL financial records stay in place. Lesson 3 runs the official Auth server locally, uses PGlite for the temporary Auth database, and captures mail on the Mac. It disables the unverified registration fixture. [See the deployment guide](auth/README.md) for the optional hosted configuration and account linking.

While Lesson 3 is running, open another Terminal at the project root for these tests.

```sh
cd mobile
npm test
node tests/auth-smoke.cjs --resend
```

The full test uses a new fictional user and waits for the 30-second resend interval. The Java suite is described below. The original Downloads folder and existing databases remain unchanged.

## Lesson 2 · Connected accounts

Record a ₹200 cash withdrawal in React Native and watch both account balances update in MySQL. [Follow the request through the Java code](learning/02-connected-accounts.md).

This project combines the supplied PennyPilot working tree with the Dhan Folio JavaScript app. The original Downloads folder, Git history and databases are untouched. The backend here includes the existing uncommitted work plus a dashboard endpoint, opt-in local web access and integration tests. See [the backend guide](backend/README.md) for details of the inherited API.

### Run Lesson 2 on this Mac

1. Open **Start Lesson 2.command** in Finder. Alternatively, open Terminal in this folder and run `./"Start Lesson 2.command"`.
2. Wait for Terminal to display the temporary password and open [Dhan Folio](http://127.0.0.1:8081). The email is already filled in. Enter the password and press **Sign in**.
3. Check that the total is ₹6,674.50. Try **Transfer** with Bank as the source and Cash as the destination. **Refresh** reads the current state from MySQL.
4. Press **Control+C** in Terminal to stop. This deletes the temporary connected database. Each launch creates fresh sample accounts and a new password. Signing out alone keeps the database running.

Use fictional data only. The class exercise runs on loopback, uses HTTP, and enables the backend's test registration route solely for this disposable database. Do not expose the launcher to a network or point it at a shared database.

### What the launcher uses

- Java 21, Python 3, Node.js with npm and the Maven wrapper. The launcher builds the backend and web app. It runs npm ci if dependencies are missing.
- This workspace already has native MySQL and a Maven cache in the adjacent work directory. The portable source ZIP excludes these caches. After moving the project, start Docker Desktop for a temporary MySQL 8.4 container, or set LESSON_MYSQL_HOME to a compatible native MySQL installation containing bin/mysqld and bin/mysql. The launcher creates a new temporary data directory. The first portable launch can require internet access.
- The preview uses port 8081, Spring Boot uses 8092 and MySQL gets a free loopback port. Stop any previous lesson before starting another. No third-party sign-in, API key or paid service is needed.

### Lesson 2 modes

| Connected accounts | Practice ledger |
| --- | --- |
| Sign in with the temporary PennyPilot email and password. The token stays in memory and expires after 15 minutes. | Choose **Open practice ledger offline** from the sign-in screen. |
| Add bank, cash and wallet accounts. Record income, expenses and transfers, conceal balances, refresh, see the latest 20 transactions and sign out. | Try editing, trash, restore, negative balance warnings and separate practice currencies. |
| Online INR example. PennyPilot has no currency field and rejects overdrafts. A retry in the same open transaction form reuses its request ID. | Device-only by default. Browser storage or Android SQLite retains the separate Lesson 1 book. Practice entries never enter PennyPilot. |

The connected ledger records transfers between fictional accounts. It cannot send payments. Connected offline sync, account currencies and negative balances remain open against [the project brief](PROJECT.md). A closed or reloaded page loses unsent form data. Check activity before re-entering any transaction with an uncertain outcome. The account creation API has no request key, so the app asks you to refresh after an uncertain account creation.

## Develop and test

For the current Lesson 11 preview, start **Start Lesson 11.command** with a fictional lesson database, then run `cd mobile && node tests/lesson11-smoke.cjs` in another Terminal. This repeatable local check confirms email sign-in, onboarding, an older loan correction, mistaken opening cancellation, explicit mapped-statement posting, foreign refunds, encrypted backup preview, replay protection, balances and logout; it does not test a physical phone or bank connection. [Local handoff](learning/local-handoff.md) has the exact preview steps.

The transaction smoke test below is specific to Lesson 2. Use the Auth smoke test at the top of this page for Lesson 3.

Open [backend/pom.xml](backend/pom.xml) in IntelliJ IDEA and [mobile](mobile) in VS Code. Restart the lesson to pick up changes in the exported web bundle. To verify the live API using a separate fictional test user, run the following in another Terminal while Lesson 2 is running.

```sh
cd mobile
npm test
node tests/lesson-smoke.cjs
```

For the full Spring Boot suite, including Lesson 3, start Docker Desktop and run the following from this project's root. The test runner creates and removes its own isolated database. A bare Maven test without the isolated database variables is intentionally rejected by PennyPilot.

```sh
cd backend
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
python3 scripts/verify-isolated.py
```

### Android development

With the lesson running, attach an authorized Android development device over USB. In a second Terminal from this project's root, use a different Metro port because the web preview occupies 8081.

```sh
cd mobile
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
adb devices
adb reverse tcp:8092 tcp:8092
adb reverse tcp:8082 tcp:8082
# Match the running launcher. Use 2 for the earlier lesson.
EXPO_PUBLIC_LESSON=3 npm run android -- --device --port 8082
```

Select the OnePlus 11R. For Lesson 3, register on the phone and read Mailpit on the Mac. For Lesson 2, use the temporary lesson password. The Android JavaScript bundle was built. Native install, USB networking, keyboard and SQLite behavior still need testing on the phone.

## Earlier lesson

[Lesson 1](learning/01-balances.md) and its [Java project](learning/lesson1-backend) are preserved. To run its optional practice sync separately, stop Lesson 2 and run `./mvnw spring-boot:run -Dspring-boot.run.profiles=lab` inside learning/lesson1-backend. From mobile, run `EXPO_PUBLIC_PRACTICE_SYNC=true npm run web -- --localhost --port 8081`, then open the practice ledger. Only the separate lesson server on port 8091 receives those fictional entries.
