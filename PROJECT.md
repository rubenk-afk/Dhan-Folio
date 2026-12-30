# Dhan Folio · Project brief

**Stage** — The existing five-tab Expo app and Spring backend include local finance flows, offline manual transaction corrections, recurring reminders, budget rollover, reviewed reimbursements, cash and personal-share reports, guarded backup restore and loan event corrections. The signed ARM64 Android preview builds locally. The [completion matrix](learning/completion-matrix.md) records remaining product gaps and separates tested local behavior from OnePlus, hosted identity and production checks. SMS and notification delivery, installation and recovery still need physical device testing.
**Goal** — A solo college project that doubles as a personal money tracker. No fixed deadline. Development must be free.  
**First device** — OnePlus 11R running Android. iOS and web follow later.

## How we will build it

Each feature starts with a small example. We trace the data from the phone to the database, implement it together, run tests and finish with an exercise. Assume beginner-level React knowledge. Use the course syllabus to explain the parts that fit the application. Keep unrelated demonstrations, such as a Thymeleaf page, in a separate learning folder.

The Dhan Folio handbook supplies the nine modules, five tabs and workflows. The Spring Boot course outline supplies the learning topics. Your explicit choices take precedence where they differ from the handbook.

## Decisions you made

| Area | Agreed direction |
| --- | --- |
| Mobile | React Native with JavaScript in VS Code. Android first. |
| Backend | Java and Spring Boot in IntelliJ IDEA. MySQL for application data. |
| Identity | Supabase Auth. Start with email, password and a verification code. |
| Protection | Password recovery, session refresh, device list and remote logout, biometric lock, optional authenticator 2FA, security history, retry controls and reauthentication for sensitive actions. |
| Offline | Allow authenticated users to enter transactions offline and sync automatically when connectivity returns. The latest edit wins on a conflict. |
| Money | Let each user enable currencies. Plan automatic conversion with a manual override. Ask about reimbursement accounting during onboarding. Allow legitimate expenses that produce a negative recorded balance after warning the user. |
| Corrections | Send unlinked refunds to review. Recalculate affected future rollover periods after historical edits. Allow a negative effective budget under full rollover. |
| Reconciliation | CSV only for checking transactions. Include recurring transactions and reminders. |
| UPI | Prioritize Google Pay. Support notification and SMS detection. Require manual confirmation for every detected payment. Include Scan & Pay with external authorization. |

## Proposed design

Start with one Spring Boot application split into business modules. This keeps development manageable for one person and lets an account transfer update both sides in one database transaction.

| Component | Responsibility |
| --- | --- |
| React Native + local Expo development build | Five tabs, forms and offline review. Use a small native Kotlin module when Android notification and SMS support is introduced. |
| SQLite on the phone | Keep a protected local copy of records and a queue of changes waiting to sync. Isolate each user's data. |
| Supabase Auth | Verify email and password, deliver verification codes and manage identity sessions. Supabase maintains its own internal Postgres identity store. |
| Spring Boot + Spring Security | Validate the token signature, issuer, audience and expiry. Map its verified subject to a user. Enforce ownership on every request and check revocation for protected operations. |
| MySQL + Spring Data JPA | Store profiles, financial accounts, transactions, review items, budgets, preferences and sync history. Keep passwords and OTPs out of these tables. |

Use Java 21, Maven Wrapper, Flyway migrations and JUnit for backend development. Use local Docker services for MySQL and Supabase, with Mailpit as the development inbox. No paid hosting or external messages are required for this test setup.

### Proposed first data model

| Record | Key fields and purpose |
| --- | --- |
| User profile | Internal ID, unique Supabase subject, reporting currency, reimbursement preference and onboarding status. |
| Account | Owner, ID, name, type, currency, opening balance and date, inclusion flag, archived status. |
| Transaction | Owner, client-generated ID, type, effective time, status, category, linked original ID where relevant, revision and deletion date. |
| Account movement | Transaction, account and signed exact amount in the account currency. A transfer has two movements. |
| Review item | Owner, source, amount, currency, reference when available, review state and optional matched transaction. Multiple signals may point to one transaction. |
| Sync operation | Owner, unique operation ID, record ID, expected revision and outcome. Replaying a successful operation returns its existing result. |

Represent money using exact amounts with currency codes. Avoid floating-point arithmetic for balances. Keep different currency totals separate until a conversion rule is selected. For transfers across currencies, retain both actual amounts and fees.

### What happens when one payment creates two alerts?

1. A Google Pay notification reports ₹825.50. An optional bank SMS describes the same payment.
2. Parse only the needed payment details on the phone. Discard unrelated content, OTPs and raw messages. Do not send the inbox to the backend.
3. Match reliable references. Flag uncertain matches for review. Equal amounts alone cannot prove two payments are the same.
4. Show the proposed payment, account and classification. Choosing an account alone never posts a transaction.
5. The user explicitly confirms once or links to an existing record. If offline, save the confirmed record and its pending sync operation together.
6. Retrying sync or receiving a late alert must never create another debit. Pending, failed or dismissed items stay out of actual totals.

Scan & Pay uses the same confirmation rule. The user authorizes payment in an external app. Returning from that app does not establish settlement. Dhan Folio never collects bank credentials or a UPI PIN.

## Learning milestones

| Milestone | Working demonstration | Concepts to learn |
| --- | --- | --- |
| 1. First calculation | Run a Java test for an opening balance, an expense and a transfer with fictional data. | Java classes, exact arithmetic, Maven and JUnit |
| 2. First connection | Sign in, fetch account balances and post transfers through Spring Boot. The web build has been tested. The OnePlus device check remains open. | HTTP, JSON, controllers, React state and error handling |
| 3. Verified onboarding | Register, read the test email, verify the code, choose preferences and create an account. | Supabase, Spring Security, MySQL, JPA and migrations |
| 4. First complete money workflow | Record an expense offline, restart the app, reconnect and verify a single MySQL record. | SQLite, REST, transactions, retries and ownership tests |
| 5. Financial workflows | Edit, delete and restore transactions. Add transfers, reconciliation, recurring plans, loans, savings, refunds and reimbursements. | Relationships, validation, queries and service tests |
| 6. Budgets and Insights | Reconcile totals across Home, Activity, reports and budgets. Test rollover and currency handling. | Aggregation, reporting, date ranges and regression testing |
| 7. UPI | Test synthetic alerts first, then opt-in detection and external payment handoff on the OnePlus. | Android permissions, Kotlin integration, matching and review |
| 8. Personal release | Test security controls, offline conflicts, export, backup, restore, privacy and deletion. | Integration tests, recovery and release checks |

### First exercise and acceptance checks

Start a bank account at ₹5,000 and cash at ₹0. Receive ₹2,500, spend ₹825.50 on groceries, then move ₹500 from the bank to cash. Predict each balance and explain which entries count as income and spending.

**Check your answer** — Bank ₹6,174.50, cash ₹500, combined ₹6,674.50. Income ₹2,500, spending ₹825.50 and net cash flow ₹1,674.50. The opening balance and transfer contribute nothing to income or spending.

Additional regression cases from the handbook and your decisions:

- A ₹1,404 November purchase refunded by ₹1,190 in December leaves ₹214 of November cost. December shows the cash receipt once. Recalculate dependent rollover periods.
- A ₹3,000 base budget with ₹4,000 of prior overspending yields a negative ₹1,000 effective allowance under full rollover. No bank balance changes.
- A ₹4,200 group payment with a ₹1,400 personal share and ₹1,400 reimbursed leaves ₹1,400 outstanding. Cash-based spending is ₹2,800. Personal-share spending is ₹1,400.
- A CSV row matching a recorded purchase must not create a duplicate. An unmatched row remains available for review.
- A user who declines SMS and notification permissions can still enter and review manual transactions.

## Working defaults for later lessons

- INR starts enabled. The lesson also supports USD, EUR, GBP and AED separately. When conversion arrives, retain original amounts, exchange-rate sources, timestamps and manual overrides. Cross-currency transfers will retain both actual amounts and any fees.
- Start with email, password and verification codes for registration, recovery and new devices. Reserve Google and phone sign-in for later review. Use 30 days as a provisional maximum for protected offline access after verification.
- Start SMS detection with new eligible messages after opt-in. Compare CSVs with the ledger and require confirmation before adding any missing rows. Calculate savings rate as income less net spending divided by positive income. Show it as unavailable otherwise.
- Keep the five tabs and the warm paper design. Develop locally in Git, with no remote publishing. Prioritize personal use and a college demo.

## Decisions still open

- Exchange-rate provider and fallback behavior during exchange-rate outages.
- Validate the proposed security settings and device clock behavior before enabling real data.
- Any additional visual references, public release plans or college submission requirements.
- Exact security timeouts, recovery procedures and retention details must be specified before using real personal financial data.

## Implementation references

- [Expo development builds](https://docs.expo.dev/develop/development-builds/introduction/) explain how to include custom native code.
- [Supabase Auth architecture](https://supabase.com/docs/guides/auth/architecture) describes its identity store. [Spring Security JWT validation](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html) covers API validation.
- [Supabase email templates](https://supabase.com/docs/guides/auth/auth-email-templates) describe six-digit confirmation codes. [Local email testing](https://supabase.com/docs/guides/local-development/cli/testing-and-linting) covers Mailpit. [Hosted email restrictions](https://supabase.com/docs/guides/auth/auth-smtp) apply to the default sender.
- [Google Play SMS permission policy](https://support.google.com/googleplay/android-developer/answer/10208820?hl=en) lists SMS-based money management as an exception subject to declaration and approval. Public distribution needs a separate review.
