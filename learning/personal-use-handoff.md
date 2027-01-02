# Dhan Folio personal-use local handoff

This is a local preview for your own learning and personal tracking. The Mac runs the backend and database; the web app and Android APK connect to it. No AWS service, bank feed or production server is active.

## Open the latest app without losing saved entries

1. If a **Start Lesson 11** Terminal window is already open, stop that window with **Control+C** and wait for `Lesson stopped.` Do not remove the app from your phone, delete `.lesson4`, or clear browser data. Starting another copy while the old one owns ports 8081/8092 will fail safely.
2. Open **Start Lesson 11.command** in the `Dhan-Folio` folder. It uses the existing private `.lesson4` state folder for the local MySQL ledger, auth data and session keys. It does not reset that folder. Leave this Terminal window running while you use the app.
3. On the Mac, open `http://127.0.0.1:8081/` and sign in. Confirm that an existing fictional account and its entries reappear after a browser reload. If this is your first launch, complete email confirmation in the local test inbox at `http://127.0.0.1:8025/`, then onboarding.
4. Before entering anything you would want to keep, open **Profile → Personal details and security → Encrypted backup and restore**, complete recent verification and download a passphrase-encrypted backup. Keep the file and passphrase in separate safe locations. On Android, you can select an encrypted backup file for that same guarded preview; follow [Lesson 28](28-backup-file-restore.md). The app's restore path requires a same-email, empty destination and explicit review; it does not overwrite the current ledger. The plain JSON export is readable by anyone with the file.
5. For Android, keep `Dhan-Folio-Android-Offline-Foreign-Restore-Preview.apk` and its `.sha256` checksum beside the project folder, connect the phone by USB with USB debugging enabled, and open **Install Android Preview.command**. The script verifies the checksum, existing package and signing certificate, updates without uninstalling, and forwards port 8092 to the Mac. The Mac and USB connection must stay available for connected features. If the phone is not detected, the script leaves it unchanged.

## Quick fictional check

Open all five tabs and choose Light, Dark and System appearance. Record a small manual entry, close and reopen the app, and check that the entry remains. Compare the Home spending figure with Insights for the same month. In Groups, review one cash entry allocated to two repayments and check that the account balance stays unchanged when allocating or unlinking. For a fictional loan with only an opening entry, follow [Lesson 26](26-loan-opening-correction.md) and check the account returns to its original balance. In Profile, choose a fictional CSV file and follow [Lesson 27](27-csv-file-selection.md); file selection and comparison alone must not change a balance. For one signed amount column, choose what negative means. For a separate direction column, choose exactly which printed label means money out and money in. Inspect both debit and credit preview rows before comparing. In Insights, pause a fictional untouched recurring plan and follow [Lesson 31](31-recurring-plan-correction.md) before resuming it. For one with history, use the reviewed successor in [Lesson 32](32-recurring-plan-successor.md). If you try Pay, cancel before authorizing in the external UPI app. Never enter a UPI PIN in Dhan Folio.

## What remains unverified

The local automated suite, web export, isolated launcher and signed APK passed. A separate disposable restart check created an INR 7.50 fictional entry, stopped the local service, reopened it from the same private state folder, refreshed its saved session and confirmed the entry and INR 107.50 account balance. That temporary state was removed afterward. No OnePlus was attached during this build, so installation, data retention through an update, camera permissions, notification delivery, SMS/notification detection, and backup recovery on that phone need a disposable on-device check. The Mac's already running lesson was left alone during testing; restart it as described above to load this source. Hosted identity, external email, HTTPS, bank settlement and cloud recovery have not been checked. This local preview depends on the Mac; it is not a standalone phone server.

A confirmed UPI observation can now be reviewed against one exact group repayment without another balance movement. See [Lesson 31](31-upi-cash-match.md). On-device UPI notifications and bank settlement remain unverified.

An unlinked manual foreign income or expense can now be corrected online after review. Use a fictional entry and an explicit rate; see [Lesson 35](35-foreign-financial-correction.md). The original and corrected account must have the same foreign currency. Linked and reconciled entries are blocked.

For a fictional bank CSV row that appears to be an existing ledger transaction, use **Profile → Compare statement CSV → Review match to existing entry**. Confirming the match saves its fingerprint without another account movement. See [Lesson 33](33-statement-existing-match.md). Mistaken matches can be undone through [Lesson 34](34-statement-match-undo.md). The bank row remains blocked from posting and keeps an audit history.

For a fictional loan with later activity, use the reviewed opening-principal correction in [Lesson 36](36-loan-opening-adjustment.md). The old entries remain visible and the correction changes the current account balance once.

Unlinked manual foreign income and expense can now be queued offline with an explicit native amount, rate and rate date. Review the pending two-currency entry before syncing; see [Lesson 37](37-offline-foreign-entries.md). Sync pending entries before making an encrypted backup.

An undone bank statement match can now be re-reviewed read-only. A unique candidate appears when the current ledger still has one exact match, and can now be relinked after explicit confirmation. Posting stays blocked. A second undo remains blocked. See [Lesson 38](38-statement-rereview.md).

For one confirmed correction of a mistaken statement undo, follow [Lesson 39](39-statement-relink.md). This changes no cash and keeps the prior audit history.

Monthly reports now show matched group repayments by cash-month category only when all active bills in that group agree on one explicit category. Otherwise they appear as unallocated. The breakdown is already included in cash flow and does not change category budgets or personal cost. See [Lesson 40](40-reimbursement-cash-categories.md).

Eligible unlinked manual foreign entries can now queue trash and restore offline. Sync rechecks the original account currency and server revision; balances change only after confirmation. Foreign amount, account and rate corrections remain online review actions. See [Lesson 41](41-offline-foreign-trash-restore.md).
