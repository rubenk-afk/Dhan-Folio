# Dhan Folio local preview handoff

This is a **local learning preview**, with the existing five tabs and Light, Dark and System appearance. It is not a hosted banking app. Use fictional entries and never enter a UPI PIN in Dhan Folio. The Pay tab opens a separate UPI app; any bank action must be reviewed there and is outside this preview test.

## Open the web preview on this Mac

1. Open **Start Lesson 11.command** in the Dhan-Folio folder. Keep its Terminal window open. Run only one lesson at a time.
2. Open `http://127.0.0.1:8081/` in the Mac browser. The local API stays on port 8092 and the fictional email inbox is at `http://127.0.0.1:8025/`.
3. Use a fictional account. The preview stores its lesson database locally on this Mac. Closing the browser does not stop the server; Control+C in the lesson Terminal window does.
4. Try the five tabs, appearance selector, a small manual entry, a category budget, monthly report and the refund review. In **Profile → Compare statement CSV**, paste a fictional statement, explicitly map its date, description, debit and credit columns or one signed amount with a chosen negative direction, preview the mapped rows, then compare without selecting anything to post. Switch the spending preference and compare Home to the report using [Lesson 22](22-home-spending-summary.md). For partial group reimbursement, follow [Lesson 21](21-partial-reimbursement-cash.md). For a confirmed UPI receipt, follow [Lesson 31](31-upi-cash-match.md). To link a statement row to an existing entry without posting it twice, follow [Lesson 33](33-statement-existing-match.md). To undo a mistaken match without releasing its fingerprint for posting, follow [Lesson 34](34-statement-match-undo.md).

## Update the OnePlus preview

1. Start Lesson 11 on the Mac and leave it running.
2. Connect the OnePlus 11R by USB, enable USB debugging, and approve the phone's debugging prompt.
3. Keep **Dhan-Folio-Android-Offline-Foreign-Correction-Preview.apk** beside the Dhan-Folio folder and open **Install Android Preview.command**. It checks the package ID and signing certificate before updating with `adb install -r`, then forwards phone port 8092 to the Mac. **Do not uninstall the old app**: the update uses the same application ID and signing key to preserve local app data.
4. Open Dhan Folio on the phone and sign in with a fictional account. Check Home, Activity, Pay, Insights and Profile; Light, Dark and System; a manual entry; native and reporting amounts in a reviewed foreign refund; a partial group repayment; [one cash entry allocated across repayments](25-group-cash-allocation.md); restart and session persistence. Follow [Lesson 26](26-loan-opening-correction.md) to review a fictional mistaken loan opening, [Lesson 27](27-csv-file-selection.md) to choose a fictional CSV file, and [Lesson 28](28-backup-file-restore.md) to check an encrypted backup file without restoring real data. Use a simulated/cancelled UPI handoff only. Check camera, SMS/notification permissions and reminders with test material.
5. If Android reports a signature mismatch, stop rather than uninstalling. Keep the previous APK and any backup. The physical phone has not been available to this build session, so these checks remain to be done on-device.

The APK and installer do not include the Spring backend or MySQL. The Mac must remain connected by USB for this local Android preview. The standalone web build needs a public HTTPS API before it can be hosted; Amplify configuration is prepared but no AWS resource has been created.

## Backup and recovery

Profile provides a passphrase-encrypted backup and a read-only restore preview. A local integration drill used only disposable fictional MySQL data: it created an encrypted backup, restored into an empty same-email ledger, checked balances and remapped links including two partial group repayments, and blocked replay. See [the backup guide](encrypted-backup.md). This is not a production or OnePlus recovery test. Keep a backup file and its passphrase separately; do not try restore on a real ledger during preview testing.

## What was verified here

The project source is the Expo React Native app in `mobile/` and Spring Boot API in `backend/`. The local lesson runner is `lesson.py`; **Start Lesson 11.command** launches it. The latest check ran a disposable copy on alternate loopback ports because Ruben's normal lesson was already open: web returned HTTP 200 and the protected API rejected an unauthenticated request with HTTP 401. The repeatable `mobile/tests/lesson11-smoke.cjs` check creates a new fictional account, confirms its email, completes onboarding, reverses an older loan repayment once, corrects a fictional loan opening after interest and verifies replay without changing the final balance, corrects a paused recurring plan before history, creates a reviewed successor for a plan with history, posts a reviewed direction-marked statement row, corrects an unlinked foreign entry with exact native and reporting balances, refunds a foreign entry, allocates a group receipt across two repayments, checks replay and over-allocation, unlinks one allocation without another cash movement, cancels a fictional loan opening with safe replay, previews a locally selected encrypted backup, confirms that a nonempty ledger cannot be overwritten, then logs out. With the normal launcher running, use `cd mobile && node tests/lesson11-smoke.cjs` from the Dhan-Folio folder on a fictional lesson database. It contacts only local loopback services and creates a new fictional account each run. The [completion matrix](completion-matrix.md) distinguishes locally tested behavior from the remaining device and hosted checks. The automated suite runs against an isolated MySQL database and fictional accounts. Current signed APK details, checksum and install steps are in [Android preview build](android-preview.md).

For transaction category corrections, open Activity → Transaction history, choose an entry, select **Review** beside the new category, then confirm the displayed old and new categories. This online change updates category budgets and reports without moving cash. A stale transaction screen must be refreshed. Older preview apps that omit the revision will receive a validation error; install the latest preview before changing categories.

For an unlinked fictional foreign income or expense, Activity → Transaction history now offers a reviewed native amount, same-currency account and manual-rate correction. The rate date and reporting amount must be entered explicitly. See [Lesson 35](35-foreign-financial-correction.md). Linked or reconciled entries are blocked, and a foreign financial correction needs the Mac connection.

Linked transaction details can now be corrected online in Activity → Transaction history. Review the new description, merchant and note before confirming. The server requires a fresh revision and does not move cash or change the date of a linked entry. Older previews that omit a revision receive a validation error; use the latest preview.

For a fictional loan with later repayment or interest, open **Insights → Loans and savings goals → View entries → Review opening amount correction**. Review the present-day account delta and outstanding amount before confirming. See [Lesson 36](36-loan-opening-adjustment.md).

Unlinked manual foreign income and expense can now be queued offline with an explicit native amount, rate and rate date. Review the pending two-currency entry before syncing; see [Lesson 37](37-offline-foreign-entries.md). Sync pending entries before making an encrypted backup.

An undone bank statement match can now be re-reviewed read-only. A unique candidate appears when the current ledger still has one exact match, and can now be relinked after explicit confirmation. Posting stays blocked. A second undo remains blocked. See [Lesson 38](38-statement-rereview.md).

For one confirmed correction of a mistaken statement undo, follow [Lesson 39](39-statement-relink.md). This changes no cash and keeps the prior audit history.

Monthly reports now show matched group repayments by cash-month category only when all active bills in that group agree on one explicit category. Otherwise they appear as unallocated. The breakdown is already included in cash flow and does not change category budgets or personal cost. See [Lesson 40](40-reimbursement-cash-categories.md).

Eligible unlinked manual foreign entries can now queue trash and restore offline. Sync rechecks the original account currency and server revision; balances change only after confirmation. Foreign amount, account and rate corrections can now queue after explicit review; see [Lesson 42](42-offline-foreign-correction.md). See [Lesson 41](41-offline-foreign-trash-restore.md).
