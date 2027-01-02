# Lesson 41 · Offline foreign trash and restore

An unlinked manual foreign income or expense can now be moved to trash, or restored from the 30-day trash, while the phone is offline. Review the transaction first. The app saves the expected server revision, one stable operation ID, the original account and currency, and the exact native and reporting amounts in its owner-scoped durable queue. Confirmed balances remain unchanged until sync succeeds.

On sync, the app checks the signed-in owner and session, then confirms that the original foreign account still exists, is active, and still uses the saved currency. The existing backend mutation uses the transaction's native amount for the account balance and its reporting amount for reports. The same operation ID can be replayed after a lost reply without a second movement. A stale revision, linked entry, archived or changed account, expired trash, or ownership mismatch blocks the operation for review; the queue cannot silently overwrite it. Remove the blocked entry, refresh online, and review any new action. An older cached trash row that lacks its account and payment-source fields must be refreshed online before it can queue.

Foreign **amount, account, and rate corrections** still require the existing online reviewed screen. No exchange rate is guessed during trash or restore: each action reverses or reapplies the immutable original native and reporting snapshots. The transaction's original date and category remain unchanged. Test with fictional data before using a personal ledger; phone persistence and reconnect behavior still need an authorized OnePlus test.

Later update: [Lesson 42](42-offline-foreign-correction.md) adds a reviewed offline queue for those unlinked manual foreign corrections.
