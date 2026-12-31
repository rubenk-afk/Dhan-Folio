# Lesson 37: offline foreign income and expense

After signing in online once, choose an active foreign-currency account and record a fictional manual income or expense. Enter its native amount, the exact reporting-currency amount, your explicit rate and the rate date. The app checks native amount × rate, rounded to cents, and saves the snapshot on this device when offline. It does not fetch or guess a rate.

The pending list shows both currencies and the saved rate/date. **Sync now** sends the same immutable request ID when the connection returns. The server validates the snapshot, account ownership, native currency, rate date and sufficient balance. If the account changed or was archived while offline, the queued entry is blocked; remove it and create a new reviewed entry from current account data. A lost reply can be retried with the same request ID without another cash movement. Signing out or an expired session requires a fresh sign-in before adding or syncing entries.

Foreign refunds, financial corrections, trash and restore remain online-only review actions. A local backup contains the confirmed server ledger after sync; pending entries live only in the device queue and should be synced before relying on a backup. Physical OnePlus storage, restart and update retention still need testing.
