# Dhan Folio personal-use local handoff

This is a local preview for your own learning and personal tracking. The Mac runs the backend and database; the web app and Android APK connect to it. No AWS service, bank feed or production server is active.

## Open the latest app without losing saved entries

1. If a **Start Lesson 11** Terminal window is already open, stop that window with **Control+C** and wait for `Lesson stopped.` Do not remove the app from your phone, delete `.lesson4`, or clear browser data. Starting another copy while the old one owns ports 8081/8092 will fail safely.
2. Open **Start Lesson 11.command** in the `Dhan-Folio` folder. It uses the existing private `.lesson4` state folder for the local MySQL ledger, auth data and session keys. It does not reset that folder. Leave this Terminal window running while you use the app.
3. On the Mac, open `http://127.0.0.1:8081/` and sign in. Confirm that an existing fictional account and its entries reappear after a browser reload. If this is your first launch, complete email confirmation in the local test inbox at `http://127.0.0.1:8025/`, then onboarding.
4. Before entering anything you would want to keep, open **Profile → Personal details and security → Encrypted backup and restore**, complete recent verification and download a passphrase-encrypted backup. Keep the file and passphrase in separate safe locations. The app's restore path requires a same-email, empty destination and explicit review; it does not overwrite the current ledger. The plain JSON export is readable by anyone with the file.
5. For Android, keep `Dhan-Folio-Android-CSV-File-Preview.apk` and its `.sha256` checksum beside the project folder, connect the phone by USB with USB debugging enabled, and open **Install Android Preview.command**. The script verifies the checksum, existing package and signing certificate, updates without uninstalling, and forwards port 8092 to the Mac. The Mac and USB connection must stay available for connected features. If the phone is not detected, the script leaves it unchanged.

## Quick fictional check

Open all five tabs and choose Light, Dark and System appearance. Record a small manual entry, close and reopen the app, and check that the entry remains. Compare the Home spending figure with Insights for the same month. In Groups, review one cash entry allocated to two repayments and check that the account balance stays unchanged when allocating or unlinking. For a fictional loan with only an opening entry, follow [Lesson 26](26-loan-opening-correction.md) and check the account returns to its original balance. In Profile, choose a fictional CSV file and follow [Lesson 27](27-csv-file-selection.md); file selection and comparison alone must not change a balance. If you try Pay, cancel before authorizing in the external UPI app. Never enter a UPI PIN in Dhan Folio.

## What remains unverified

The local automated suite, web export, isolated launcher and signed APK passed. A separate disposable restart check created an INR 7.50 fictional entry, stopped the local service, reopened it from the same private state folder, refreshed its saved session and confirmed the entry and INR 107.50 account balance. That temporary state was removed afterward. No OnePlus was attached during this build, so installation, data retention through an update, camera permissions, notification delivery, SMS/notification detection, and backup recovery on that phone need a disposable on-device check. The Mac's already running lesson was left alone during testing; restart it as described above to load this source. Hosted identity, external email, HTTPS, bank settlement and cloud recovery have not been checked. This local preview depends on the Mac; it is not a standalone phone server.
