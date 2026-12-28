# Your data export

The Profile → Personal details and security screen offers **Download my data** on web and **Share my data export** on Android/iOS. The file is JSON format version 1. It is a readable copy for portability and review, **not an encrypted backup or a restore file**.

1. Open **Load security status**. If the authenticator is off, enter the current password and select **Verify password**. If it is on, enter a current authenticator code or unused recovery code and select **Verify code for account changes**.
2. Within five minutes, select the export action. The server checks that the recent proof belongs to this signed-in device and returns only the signed-in user's data. The response is marked `no-store` and downloads on web. On a phone, choose a private destination from the system share sheet. Sharing is limited to 2 MB of JSON on native preview builds; use web for larger exports.
3. Keep the file private. It contains balances, transactions, friend contact details, UPI references and base64-encoded receipt images. The JSON is not password protected. Delete copies from shared locations when finished.

The export includes profile preferences, accounts, categories, transactions including trash, refunds, budgets, reconciliations, loans and events, savings goals, currency transfers, recurring plans and occurrences, friends, groups, members, expenses, splits, settlements, UPI reviews and owned receipt images. The server uses explicit column lists and owner filters. It excludes password hashes, provider identity subjects, auth tokens and sessions, authenticator secrets, recovery hashes, and internal request fingerprints. Decimal amounts are strings to preserve exact cents. Rows are a consistent database snapshot; IDs preserve relationships between sections.

The export endpoint is read-only. There is no import or restore action in this increment. An encrypted backup format, restore preview, and safe deletion workflow require separate tests and are still open. This local export has not been exercised with a large real ledger or on a physical phone.
