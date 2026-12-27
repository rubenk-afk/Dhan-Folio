# Lesson 10 · Offline transactions and automatic sync

Open **Start Lesson 10.command** and visit [Dhan Folio](http://127.0.0.1:8081/) in your usual browser. This launcher uses the same saved users and ledger as Lessons 4–9. Run one launcher at a time. On another Mac, follow [the setup guide](../auth/README.md) first.

1. **Sign in while connected.** Complete setup if this is a new account. Wait for **Up to date**. The app saves the profile, active accounts, categories and dashboard snapshot. It also saves the current server session's expiry for offline access. The browser prepares its app files for offline reopening after this first visit.
2. **Disconnect and create an entry.** Use your browser's developer tools to put the tab offline, or disconnect the phone from the backend. On Home choose Expense, Income or Transfer. Enter a name, amount, accounts and optional category, then save. The entry appears under **Waiting for server confirmation**.
3. **Close and reopen.** Reload the browser tab or restart the native app. The saved entry and last confirmed balances should still appear. Offline access requires an unexpired remembered session. The existing biometric prompt applies if you enabled it.
4. **Reconnect.** Keep the app open or return it to the foreground. Sync runs on reconnection in the browser, on returning to the app, and every 15 seconds while the app is running. You can also choose **Sync now**. The pending entry disappears after server acknowledgement. The dashboard then refreshes from MySQL.
5. **Check a rejection.** If another device has spent the available balance or archived the selected account, the backend may reject your queued entry. It remains visible with the error. Later entries pause behind it. Resolve the account or balance issue and retry, or choose **Remove rejected entry**. A queued entry with an uncertain server outcome stays saved until the server can answer.

## What the balances mean

The dashboard displays the last confirmed server balances and their saved timestamp. Queued entries are listed separately. For example, with Cash ₹250.00, an offline ₹25.50 lunch appears as pending while Cash still shows ₹250.00. Once confirmed, Cash becomes ₹224.50.

Each new transaction is saved locally before any network submission. The saved payload includes its request ID and original transaction date. Reopening the app or retrying uses that same immutable payload. PennyPilot's existing transaction service recognizes the request ID and returns the original result after a lost response. This is what prevents another debit.

Changing an existing transaction, creating an account, budgets, group bills, settlements and UPI confirmation continue to use their online APIs. This lesson adds offline creation of income, expense and transfer transactions. Full offline editing and conflict resolution across devices remain separate work.

## Storage and account boundaries

- Native builds use encrypted Expo SecureStore entries in small chunks. A new generation becomes current only after all its chunks are saved. This keeps the last complete snapshot readable if a save fails partway. This lesson uses the installed secure storage library for the bounded queue instead of introducing a new native database dependency. [Expo SecureStore](https://docs.expo.dev/versions/latest/sdk/securestore/)
- The web build uses IndexedDB for profile, snapshot and queue data. It retains no access token in the offline database. The existing HttpOnly refresh cookie restores online API access. Browser profile access also gives access to its local offline data.
- The queue is keyed by the stable backend user ID. Before uploading, the app asks the backend which user owns the session and checks it against the queue owner.
- Signing out clears the active offline entry point. Unsynced entries remain associated with their original account and become available after that account signs in again. Confirmed server logout requires connectivity.
- Offline access expires with the remembered server session. Revocation on another device is detected when the app reconnects. A failed authorization stops sync and asks for sign-in.
- There is a limit of 100 pending entries. Clearing browser data, uninstalling the Android app or losing secure storage can remove unsynced entries. They reach MySQL only after successful sync.

The web worker caches app assets. It bypasses the backend API. Allow the first online load to finish before testing an offline reload. Desktop web offline mode requires a browser with Web Locks support so simultaneous tabs serialize changes to the queue.

## Code walkthrough

| File | Purpose |
| --- | --- |
| mobile/offlineCore.js | Durable queue operations, immutable IDs, ownership checks, retry and rejection handling |
| mobile/offlineStorage.js | Native secure snapshot generations |
| mobile/offlineStorage.web.js | Atomic IndexedDB snapshot writes |
| mobile/offline.js | Serialize queue changes, including across browser tabs |
| mobile/Connected.js | Offline restore, pending entries and automatic sync triggers |
| offline-worker.js and lesson.py | Generate and serve the cached web app assets |
| backend/.../controller/ProfileController.java | Return the stable user ID with the authenticated profile |
| backend/.../service/TransactionService.java | Existing ownership checks, request-ID handling and atomic account updates |

## Repeat the checks

With Lesson 10 running, open another Terminal at the project root.

```sh
cd mobile
npm test
node tests/offline-smoke.cjs
```

The live exercise creates a separate fictional account. It writes a pending expense to disk, creates a new queue instance, simulates a lost reply after MySQL commits, and retries. It verifies one expense, the original date, and the expected balances. It then queues income and a transfer and checks the final total.

The browser acceptance test saved a ₹1.25 entry named **Offline preview test** in the demo account while the tab's network was disabled. It survived a reload and synced automatically after network access was restored. That fictional entry remains in the demo ledger.

Validation passed 88 backend tests, 16 JavaScript tests, the live MySQL exercise, and web and Android JavaScript exports. Native device storage, background suspension and the OnePlus acceptance check remain unverified. The earlier native build still needs Android NDK 28.2.13676358.

To use the lesson on a USB-connected Android development phone after the native prerequisites are installed, run the following commands.

```sh
adb reverse tcp:8092 tcp:8092
cd mobile
EXPO_PUBLIC_LESSON=10 npx expo run:android
```

Automatic sync runs when the app is active or resumes. Android and iOS may suspend an app in the background. Keep the app open after reconnecting until it reports **Up to date**.
