# Lesson 11 · Recurring transactions and reminders

The working project is the **Dhan-Folio** directory inside this workspace's **outputs** folder. Open **mobile** in VS Code for React Native and **backend/pom.xml** in IntelliJ IDEA for Spring Boot.

| File | What we build there |
| --- | --- |
| mobile/App.js | App entry screen, practice mode and connected app selection |
| mobile/Connected.js | Signed-in navigation, dashboard, offline queue and reminder summary |
| mobile/RecurringPlans.js | Lesson 11 schedule forms, due entries, pause/resume and history |
| mobile/reminders.js | Optional local notifications on Android and iOS |
| mobile/reminders.web.js | Web reminder behavior |
| backend/src/main/java/com/pennypilot/controller/RecurringController.java | Authenticated schedule API |
| backend/src/main/java/com/pennypilot/service/RecurringService.java | Date calculations and atomic posting |
| backend/src/main/java/com/pennypilot/service/RecurringRunner.java | Automatic due-entry worker |
| backend/src/main/resources/db/migration/V13__recurring_transactions.sql | MySQL schedules and occurrence history |

## Start and create a plan

1. Double-click **Start Lesson 11.command**. Open [Dhan Folio](http://127.0.0.1:8081/) and sign in. The launcher uses the saved lesson database from Lessons 4–10. Keep one launcher running at a time.
2. Open **Insights → Recurring transactions and reminders → New recurring transaction**.
3. Enter **Monthly internet**, amount **499.00**, type **EXPENSE**, and choose the paying account. Select an expense category if needed.
4. Enter today's date as **YYYY-MM-DD**, choose **MONTHLY**, and select **On the due date**. Leave **Automatically record due entries** off for this first exercise. Save the plan.
5. The plan shows **Due now**. The account balance stays the same until you choose **Record Monthly internet**. Choose Record only after deciding the entry belongs in your ledger. Your account then decreases by ₹499.00, and the next due date advances by one month. **Show history** displays the occurrence and its transaction ID.

Home shows a recurring reminder when a plan is due or within its reminder window. The app refreshes the summary while active and when it returns to the foreground. Use **Refresh plans** for an immediate check. Plan creation and occurrence processing require connectivity. Lesson 10's queue continues to support ordinary offline income, expense and transfer entries.

## Try skip and pause

Create another small weekly plan due today. Choose **Skip this occurrence**. Its next date advances by one week, and history records SKIP. Skipping changes no account balance.

Choose **Pause** to stop a plan's reminders and automatic processing. **Resume** makes any missed due occurrence available again. A paused plan retains its next date and history. To replace the amount, accounts or frequency, pause the old plan and create a new one with the desired terms.

## Understand the calendar

The lesson follows the backend's **Asia/Kolkata** calendar. Dates specify ledger dates.

| Repeat | Next date |
| --- | --- |
| Daily | Following calendar day |
| Weekly | Seven days later |
| Monthly | Same original day in the next month, capped at that month's final day |
| Yearly | Same original month and day next year, capped for leap-day schedules |

For a monthly plan starting January 31, February's date becomes February 28 in an ordinary year, then March returns to March 31. A yearly February 29 schedule returns to February 29 in a leap year. The original first date remains the calendar anchor.

## Enable automatic recording

Create a separate plan and explicitly enable **Automatically record due entries**. Spring checks due automatic plans every 30 seconds while the backend runs. The worker records one overdue occurrence per plan per pass, with up to 50 due plans per pass. A stopped backend processes missed occurrences after it starts again.

Automatic recording adds income, expenses or transfers to your ledger. A real bank payment still requires your normal payment method. Use automatic recording only for entries you want the ledger to assume on the due date. Review mode remains the default.

Insufficient funds, an archived account or an unavailable category leaves the occurrence unrecorded. The plan shows an error and retains its due date. Resolve the issue, skip the occurrence, or pause the plan. A successful retry clears the error.

## Enable device reminders

On a native build, open the recurring screen and choose **Enable device reminders**. Grant permission if desired. The app schedules a generic local reminder around 9 AM India time on the selected reminder day. For example, a June 10 due date with a three-day reminder uses June 7. Upcoming notifications describe no amount or merchant.

The device schedules the next known reminder for up to 50 active plans. Reopening the app refreshes these notifications as plans advance or pause. Overdue reminders stay visible in the app. Updates made on another device reach this device's schedule when it reconnects and refreshes. Operating-system delivery timing depends on device settings. **Disable device reminders** cancels the recurring notifications. Sign-out also clears them.

The browser displays the due reminder summary inside the app. Native notifications require rebuilding the Android app after installing the added Expo plugin. Physical notification delivery remains unverified on this Mac. [Expo notification documentation](https://docs.expo.dev/versions/latest/sdk/notifications/)

The native preview now compiles successfully on this Mac with **NDK 28.2.13676358**. Use the [Android preview instructions](android-preview.md) for the bundled APK. For a development build with your USB-connected OnePlus, use the following commands after configuring the SDK.

```sh
adb reverse tcp:8092 tcp:8092
cd mobile
npm ci
EXPO_PUBLIC_LESSON=11 npx expo run:android
```

## Follow one request

The form assigns a creation request ID before saving a plan. Spring checks account and category ownership and saves the recurring template in MySQL. A repeated create request with the same details returns the existing plan.

For each due date, the backend derives a fixed transaction request ID from the user, plan and date. Recording calls the existing TransactionService. The transaction, occurrence record and next date commit together. Concurrent or repeated requests return the same occurrence. A failed transaction rolls back all three changes.

| Operation | API under /api |
| --- | --- |
| Create or list plans | POST or GET /recurring |
| Pause or resume | PATCH /recurring/{id} |
| Record or skip a due occurrence | POST /recurring/{id}/occurrences |
| Read recent occurrence history | GET /recurring/{id}/history |

The automatic worker is enabled by **APP_RECURRING_ENABLED=true** in the Lesson 11 launcher. A hosted deployment must enable that setting for automatic processing. Local plans persist in the same private **.lesson4** database directory as the earlier lessons.

## Verify the exercise

With Lesson 11 running, open another Terminal in the project root.

```sh
cd mobile
npm test
node tests/recurring-smoke.cjs
```

The test creates a fictional user. It checks schedule creation retries, concurrent recording, reminders, future-date rejection, pausing, skipping, automatic processing and insufficient-funds rollback. It waits up to 40 seconds for the server worker.

The full backend suite passed **90 tests**, including monthly and leap-year date cases. The JavaScript suite now passes **18 tests**. The native ARM64 release preview compiled successfully, including the UPI module, and its APK signature verified. Device installation and notification delivery remain open because no phone was connected.

The browser check created a fictional **Demo subscription** plan in the demo account, due December 23, 2026, for ₹49.00 with a one-day reminder. It remains in review mode and has posted no transaction. The launcher now runs a private copy of the backend JAR so rebuilding or running Maven verification cannot replace the running server's classes.

For a paused plan with no occurrence history, use [Lesson 31](31-recurring-plan-correction.md) to review and correct future terms.
