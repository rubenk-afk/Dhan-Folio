# Offline transaction corrections

The app keeps the latest 100 active transactions and latest 100 trash entries with the last confirmed balances after an online sign-in. A session must still be valid to open and edit this saved snapshot. Only ordinary manual entries can be changed offline. UPI, refunded, shared and recurring-linked records need their dedicated online correction flow.

1. Start the Lesson 11 backend, sign in, and open **Activity → Transaction history** once while online to confirm the snapshot. Use fictional accounts and entries.
2. Disconnect the phone or web browser. Open a saved manual entry, change its amount, account or description, then save. You can also move it to trash or restore a saved trash entry. The change appears in the sync queue. Balances remain marked as the **last confirmed** server values until sync succeeds.
3. Reconnect and choose **Sync now**, or let the automatic sync run. Each queued operation keeps one immutable request and operation ID. The backend checks the saved revision and adjusts balances atomically. Replaying an edit, trash or restore after a lost reply cannot apply its balance movement twice.
4. If another device changed the transaction, the queue stops and shows the latest server version. The app does not overwrite it. Remove the rejected change, refresh the transaction history and make a new edit if still needed. Later queued items wait until the conflict is resolved.
5. If the session expired or was revoked, sign in online again with the same account. Pending work remains stored under that account and cannot sync under another user. Sign-out removes the active offline access hint.

The backend adds `V15__transaction_edit_replay.sql` for financial edit replay keys. Back up the MySQL database before updating. Offline snapshot storage is local to the device; reinstalling the app or clearing its data can remove pending work. On web, the snapshot remains in that browser's IndexedDB until its site data is cleared, so use a private device for financial entries. A 30-day trash retention period still applies. Account creation, categories, linked transaction correction and budgets are not editable offline.
