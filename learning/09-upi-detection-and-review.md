# Lesson 9 · UPI detection and transaction review

Double-click **Start Lesson 9.command**, open [Dhan Folio](http://127.0.0.1:8081) and choose **UPI review**. The launcher uses your saved lesson ledger. Use an INR ledger for UPI captures.

1. Choose **Create two fictional matching alerts**. This creates a notification observation and an SMS observation for a ₹25.50 payment with the same reference. Your account balance stays the same while both await review.
2. Open the possible duplicate and choose **Dismiss alert**. Open the other observation, check its amount and direction, and select the account that paid.
3. Choose **Confirm reviewed transaction** after checking the payment. Return to the dashboard. The selected account falls by ₹25.50 once. Refreshing and retrying a reviewed observation cannot debit the account again.
4. If you already recorded a matching purchase manually, use **Link existing** from the suggested matches. That connects the capture to the existing ledger entry. The duplicate checker also looks for nearby transactions with matching amount and direction. Only select **I verified this is a separate payment** after establishing that the payments are distinct.
5. Use **Dismiss alert** for irrelevant observations. Review history remains available through the paginated inbox.

On Android, build a native development app to include `mobile/modules/upi`. Expo Go and the browser can exercise review and the fictional sample. The Android module uses a notification listener and an SMS receiver for new incoming alerts. [Android notification listeners](https://developer.android.com/reference/android/service/notification/NotificationListenerService) · [Incoming SMS broadcasts](https://developer.android.com/reference/android/provider/Telephony.Sms.Intents) · [Expo local modules](https://docs.expo.dev/modules/get-started/)

With Android Studio's SDK and a USB-connected development phone, start the lesson server on your Mac, then run the following from the project folder.

```sh
adb reverse tcp:8092 tcp:8092
cd mobile
npm ci
EXPO_PUBLIC_LESSON=9 npx expo run:android
```

Sign in on the phone and open **UPI review**. Read the collection description, then choose **Enable Google Pay notifications** and grant notification access in Android Settings. Choose **Enable SMS and notifications** only if you want SMS collection too. Android asks for RECEIVE_SMS permission. Declining access leaves manual entry available. Google Play distribution of SMS access requires eligibility and a permissions declaration. [Google Play SMS policy](https://support.google.com/googleplay/android-developer/answer/10208820)

Return to the app after a new alert and choose **Sync detected alerts**. The native listener accepts Google Pay's package. The SMS receiver considers new messages containing UPI. The initial parser recognizes INR, Rs and ₹ amounts and common English paid, debited, sent, credited and received terms. It skips alerts containing OTP, PIN, pending, failed, declined or request, and skips text containing multiple currency amounts. Other bank formats and languages may need parser extensions. Check your bank and enter an unsupported payment manually.

Parsed observations are queued in private app preferences, with a maximum of 200. The queue stores amount, inferred direction, reference, source and capture time. Full SMS and notification text is discarded after parsing. Sync uploads only observations for the session that enabled collection. A successful server response removes the queued item. A network retry preserves its event ID. Signing out or choosing **Stop detection and clear local queue** disables collection and clears the queue. Enable collection again after a fresh login. Android backup is disabled for the app.

The service records callback time as the observation time. Delayed callbacks can require extra attention when comparing transactions. Notification updates can produce another candidate, which enters the same duplicate review process. The parser provides a candidate for your review. Confirmation is what creates an income or expense entry.

The source files work together as follows.

| File | Responsibility |
| --- | --- |
| `modules/upi/android/src/main/java/dev/dhanfolio/upi/UpiModule.kt` | Receivers, local parsing, queue and Expo bridge |
| `UpiReview.js` | Consent actions, sync, review, account selection, corrections, link and dismiss |
| `UpiCaptureService.java` | Event-ID retry handling and cross-source duplicate hints |
| `UpiReviewService.java` | Ownership checks, matching, reference protection and atomic posting |

Run the automated review exercise with the local launcher running.

```sh
cd mobile
npm test
node tests/upi-smoke.cjs
```

It creates a fictional verified user, submits a pair of matching alerts, retries a capture, dismisses the duplicate, confirms one debit and checks that a repeated reference is rejected. Stop the lesson with **Control+C** after finishing. Physical SMS delivery, Google Pay notification formats and OnePlus background behavior require an on-device acceptance check.

Validation on this Mac passed 88 backend tests, 11 JavaScript tests, the live UPI smoke test and web/Android JavaScript exports. Expo prebuild recognized the native module and generated Android configuration. Native compilation stopped because the installed Android SDK lacks NDK 28.2.13676358. Install that NDK through Android Studio SDK Manager before running the native build. The Kotlin listener and device delivery remain unverified. The ZIP contains source and local-module configuration, with generated build directories excluded.
