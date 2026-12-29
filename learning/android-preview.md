# Android preview build

The current preview APK is **Dhan-Folio-Android-Loan-Reversal-Preview.apk**, beside the project folder. The offline correction, connected transaction, QR, appearance and earlier known-good APKs are retained. It includes the app's JavaScript, the native UPI module and the notification library. Metro is unnecessary for this build. It connects to the local Spring backend at http://127.0.0.1:8092 through USB forwarding.

1. Start **Start Lesson 11.command** on the Mac.
2. Connect the OnePlus 11R over USB. Enable USB debugging on the phone and approve its debugging prompt.
3. Keep the new APK beside the **Dhan-Folio** folder and run **Install Android Preview.command**. The installer uses a separate ADB server on port 5038.
4. Open Dhan Folio on the phone and sign in. The test inbox remains at http://127.0.0.1:8025 on the Mac.
5. Open **Insights → Recurring transactions and reminders** and enable device reminders if desired. The phone shows the notification permission prompt.

The update uses the same generated Android development key and application ID as the earlier preview. The installer uses `adb install -r`, which updates the app in place and preserves its data. Do not uninstall the app first. Keep a separate backup of any data you care about. Use fictional data for this preview. It targets ARM64 devices, including the OnePlus 11R. The local preview network configuration permits HTTP only for localhost and 127.0.0.1. [Android network configuration](https://developer.android.com/privacy-and-security/security-config)

To rebuild, run **Build Android Preview.command**. On this Mac, the script uses the private SDK under **work/android-sdk**, NDK 28.2.13676358, Build Tools 37.0.0 and CMake 3.22.1. Gradle 9.4.1 and its cache are also in the workspace. The source ZIP excludes these downloaded tools and generated native build folders. Another Mac needs its own Android SDK and the same build dependencies.

The **FOLIO_LOCAL_PREVIEW=true** flag activates the Expo configuration plugin in **mobile/plugins/withLocalPreview.js** for the preview build. Normal prebuilds leave that plugin inactive.

Validation for the original preview completed on this Mac; appearance update results are recorded below.

- Android release compilation and lint passed.
- The custom UPI Kotlin module compiled.
- APK Signature Scheme v2 verification passed.
- The APK contains the bundled app and ARM64 native libraries.
- All 21 JavaScript tests passed, including reminder refresh, pause, permission denial and sign-out.
- No Android phone was connected, so installation, notification delivery and real UPI capture remain unverified.

The reminder update preserves unchanged scheduled notifications instead of cancelling and recreating them on every refresh. Changed dates and paused plans update only their own notifications.

## Appearance update verification

The new APK was built from the current Light/Dark/System source with the same local USB API URL, `http://127.0.0.1:8092`. It includes the compiled native UPI module and notifications. Release compilation and lint passed. Android package `dev.dhanfolio.lesson`, versionCode 1, ARM64 architecture and v2 signing certificate SHA-256 `fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c` match the earlier preview. The APK contains `assets/index.android.bundle`, including appearance settings and the local backend URL. SHA-256 of the new APK: `66f1489ed80f2fbfd5fcec435c26d3f6c42687c136022d46cb257a156552bd97`. The earlier APK remains unchanged. All 21 JavaScript tests passed, and the local web entry point returned HTTP 200. No phone was attached, so device appearance, data retention after install, notification delivery and UPI capture remain unverified.

On the phone, start **Start Lesson 11.command** on the Mac, connect the OnePlus with USB debugging, then run **Install Android Preview.command**. It checks for the new APK, installs with `adb install -r`, and forwards phone port 8092 to the Mac. Open Dhan Folio and choose **Profile → Settings → Appearance**. Switch Light/Dark, choose System and change the phone's OS theme, fully close and reopen the app, then check Home, Activity, Pay, Insights, Profile, the transaction form, an input keyboard, and a reminder permission/dialog. Use fictional test data. Existing app data should still be present after the update; stop if Android reports a signature mismatch rather than uninstalling. SMS/notification capture requires separate on-device permission and a test message.

The UPI handoff preview adds a pending local draft and explicit bank-check step; see [the payment walkthrough](12-upi-handoff.md).

## Transaction correction update verification

The new ARM64 APK passed Gradle release compilation and lint. It retains package `dev.dhanfolio.lesson`, versionCode `1`, and the same v2 signing certificate SHA-256 `fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c`; Android can install it as an update with `adb install -r`. It contains `assets/index.android.bundle`. SHA-256: `9d646d09f9859dfb66d331cf0531e62ac751a68cb7c6e5084c12dd067b385b57`. The 97 backend and 24 JavaScript tests passed. No phone was attached, so data preservation after install, camera, UPI and notifications still need device checks. Use only fictional entries, and review an ordinary manual expense in **Activity → Transaction history**: edit its amount/account, move it to trash, then restore it. The prior APKs remain available for comparison.

## Offline correction update verification

The new **Dhan-Folio-Android-Offline-Corrections-Preview.apk** passed release compilation and lint. It retains package `dev.dhanfolio.lesson`, versionCode `1`, the same v2 signing certificate SHA-256 `fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c`, ARM64 libraries and `assets/index.android.bundle`. SHA-256: `f5c6526d07091e6a5aee1dc4676348716d77526700b08eba3e921e9b2333eced`. The final isolated MySQL suite passed 98 tests; 29 JavaScript tests and the static web export passed. The local web sign-in and practice entry points loaded. The connected transaction UI could not be exercised there without an authenticated running lesson server. No Android phone was attached, so installation, offline handoff, local data preservation, UPI and notifications remain to be checked on the OnePlus. Follow [the offline correction walkthrough](14-offline-corrections.md) with fictional data.

## Budget planning update verification

The new **Dhan-Folio-Android-Budgets-Preview.apk** passed Android release compilation and lint. It retains package `dev.dhanfolio.lesson`, versionCode `1`, the same v2 signing certificate SHA-256 `fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c`, ARM64 libraries, the final budget form in `assets/index.android.bundle`, and the USB preview API URL. APK SHA-256: `375689859717d6c577f26931d422a989b2fe1b120a662cce68f39d97a49ea2d2`. The earlier offline APK hash remains unchanged. The isolated MySQL suite passed 101 tests with zero failures; all 29 JavaScript tests and the production web export passed. The local web sign-in and fictional practice ledger loaded. A connected budget screen requires an authenticated running lesson server and was not verified in that browser check. No Android device was attached, so installation, data retention, camera/UPI, reminders and live budget interaction remain device checks.

For a phone check, start **Start Lesson 11.command**, connect the OnePlus with USB debugging and run **Install Android Preview.command**. It uses `adb install -r` and forwards port 8092; do not uninstall the earlier app. Sign in with a fictional account. Open **Insights → Categories and budgets**, add a budget and try all three rollover modes, a custom date range and a planned amount. Enter a fictional purchase in one month and a later refund, then check that the original budget changes while the cash report records the refund in its receipt month. Follow [the budget walkthrough](15-budget-rollover.md). Stop if Android reports a signature mismatch.

## Personal cost and CSV preview verification

The new **Dhan-Folio-Android-Personal-Cost-CSV-Preview.apk** passed Android release compilation and lint. It retains package `dev.dhanfolio.lesson`, versionCode `1`, ARM64 libraries and the v2 signing certificate SHA-256 `fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c`. Its JavaScript bundle includes the connected personal-cost report, CSV screen and local USB API URL. APK SHA-256: `eaf661291b8814a94317bc3c95b461def1fd60886a851be88ac300cfc29421ec`. The budget APK remains unchanged. The isolated MySQL suite passed 103 tests with zero failures, all 31 JavaScript tests passed, and the production web export passed. The web sign-in and fictional practice ledger loaded; the connected screens could not be exercised there without a running authenticated lesson server. No phone was attached, so installation and native CSV sharing remain unverified.

To update the OnePlus, start **Start Lesson 11.command** on the Mac, connect USB debugging and run **Install Android Preview.command**. It updates with `adb install -r` and forwards 8092; do not uninstall the existing app. Use a fictional account to check **Insights → Monthly report → Your share** and **Profile → Compare statement CSV**. Paste only fictional statement rows and verify that comparing leaves all balances unchanged. Follow [the walkthrough](16-personal-cost-and-csv.md). Stop if Android reports a signature mismatch.

## Loans and goals preview verification

The new **Dhan-Folio-Android-Loans-Goals-Preview.apk** passed release compilation and lint. It retains package `dev.dhanfolio.lesson`, versionCode `1`, ARM64 libraries and the v2 signing certificate SHA-256 `fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c`. The bundle includes **Loans and savings goals**, repayment and the local USB backend URL. APK SHA-256: `9678a101b9b42541621a70b271d853f42db0e09388658591eb9fcb5e5a0877f6`. The personal-cost/CSV APK remains unchanged. The isolated MySQL suite passed 106 tests with zero failures, all 31 JavaScript tests and the web export passed. The local web sign-in and fictional practice ledger loaded, but the connected loan screen was not exercised with a signed-in lesson server. No Android device was attached.

For a phone check, start **Start Lesson 11.command**, connect the OnePlus over USB with debugging enabled, and run **Install Android Preview.command**. It updates with `adb install -r` and forwards 8092; do not uninstall the current app. Sign in using fictional data, open **Insights → Loans and savings goals**, record a small fictional loan, replay its request if a save response is lost, record a partial repayment, and check the account balance and loan event history. Create a goal for a separate account, transfer fictional funds into it once, and check progress. Follow [the walkthrough](17-loans-and-savings-goals.md). Stop if Android reports a signature mismatch.

## Manual currency transfer preview verification

The new **Dhan-Folio-Android-Currency-Preview.apk** passed release compilation and lint. It retains package `dev.dhanfolio.lesson`, versionCode `1`, ARM64 libraries and the v2 signing certificate SHA-256 `fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c`. The bundle includes the currency transfer form, manual rate and local USB backend URL. APK SHA-256: `62d6113e8553a556d1716e8373caeea798d27da7b8608dd51066c70b914e7876`. The previous loans/goals APK remains unchanged. The isolated MySQL suite passed 108 tests with zero failures, all 31 JavaScript tests and the web export passed. The web sign-in and fictional practice ledger loaded, but the connected currency screen was not exercised with a signed-in lesson server. No Android device was attached.

For a phone check, start **Start Lesson 11.command**, connect USB debugging and run **Install Android Preview.command**. It updates with `adb install -r` and forwards 8092; do not uninstall the existing app. With fictional data, create a second account in a different currency, confirm the dashboard has no combined total, then use **Pay → Currency transfer** with exact source/destination amounts, a manual rate and source fee. Confirm each account balance and the immutable transfer history. Follow [the walkthrough](18-currency-transfers.md). Stop if Android reports a signature mismatch.

## Recorded loan interest preview verification

**Dhan-Folio-Android-Loan-Interest-Preview.apk** passed ARM64 release build and lint with package `dev.dhanfolio.lesson`, versionCode `1`, and the prior signing certificate SHA-256 `fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c`. APK SHA-256: `451fc84e6d5d05e80e903727f727a1d174c0bbfd7a53bee2b6931373aa0bba36`. Its bundle contains the recorded-interest form and report breakdown. The previous APKs were retained. Isolated MySQL verification passed 143 tests; 38 JavaScript tests and production web export passed. The local preview migrated to schema v25, and the web entry point and API returned HTTP 200. The practice ledger navigated through the five-tab layout. The signed-in interest screen and physical OnePlus install remain unverified.

To install this update, start **Start Lesson 11.command**, connect the OnePlus by USB with debugging enabled, then run **Install Android Preview.command**. It uses `adb install -r` and forwards port 8092; do not uninstall the current app. With fictional entries, record both lent and borrowed loan interest, retry a save and check that the account moves once while outstanding principal stays fixed. Check the monthly report's received/paid breakdown. No actual payment occurs in the app. Stop if Android reports a signature mismatch.

## Reviewed loan reversal preview verification

**Dhan-Folio-Android-Loan-Reversal-Preview.apk** passed ARM64 release build and lint. Package `dev.dhanfolio.lesson`, versionCode `1`, and signing certificate SHA-256 `fac61745dc0903786fb9ede62a962b399f7348f0bb6f899b8332667591033b9c` match the prior APK. APK SHA-256: `d2131972fd3d82e7ece39d75713a60da7186f32521e31502330b005c168ac171`. The older loan-interest APK remains intact. The native bundle contains the reviewed reversal screen and local USB backend URL. Isolated MySQL verification passed 148 backend tests, and the 39 security/privacy tests passed after the deletion-order fix; 38 JavaScript tests and production web export passed. The local preview validated all 26 migrations and served the web and API entry points. Its sign-in and fictional five-tab practice ledger rendered; a signed-in reversal screen and OnePlus install were not exercised. No phone was attached.

Start **Start Lesson 11.command**, connect the OnePlus with USB debugging enabled, then run **Install Android Preview.command**. It performs `adb install -r` using the same signing identity and forwards port 8092. Do not uninstall the app. With fictional entries, open **Insights → Loans and savings goals → View entries**, select **Review reversal of latest entry**, check the account and exact amount, then confirm. Check that an interest reversal changes cash without changing principal, while a principal repayment reversal restores principal. A second or stale reversal must be blocked. The app does not move bank funds. Stop if Android reports a signature mismatch.
