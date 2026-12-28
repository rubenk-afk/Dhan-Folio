# Connected transaction corrections and trash

This increment adds revision checked amount/account edits for unlinked manual transactions, plus a 30-day trash and restore flow. The backend applies every balance correction in a single MySQL transaction. Stale revisions, another user's records, insufficient funds, archived accounts, UPI-linked, refunded, shared-expense-linked and recurring-generated entries are rejected for financial edits or trash. These records need dedicated correction flows before they can be changed safely.

1. Start the existing Lesson 11 local backend, sign in with fictional data, and open **Activity → Transaction history**.
2. Select an ordinary manual expense. Change its amount or account and save. The client sends the revision it last read; if the record changed elsewhere, refresh and review it before trying again. Description, merchant and note changes are saved with the same financial correction when relevant.
3. Select **Move to trash**, then **Confirm move to trash**. The account receives the reversing movement once, and the entry disappears from active history and reports. Open **Show trash (30 days)** to see it.
4. Select **Restore transaction**. The original account movement is applied once and the entry returns to active history. The delete and restore buttons keep a stable operation ID during retries, so a lost response cannot apply the movement twice.
5. After 30 days a trashed entry cannot be restored. A scheduled backend cleanup purges expired trash. Back up the database before upgrading because the additive `V14__transaction_revision.sql` migration changes the transaction table.

The full edit is connected only. Offline creation and its durable queue still work as before, but offline edits, deletes and restores are not yet available. They need a cached transaction snapshot, immutable mutation payloads and revision-aware replay before they can be safely enabled. See [the completion matrix](completion-matrix.md).

Automated verification uses isolated fictional MySQL accounts: 97 backend tests covered exact account movement, stale and concurrent edits, foreign-user access, linked refunds, transfer trash/restore, idempotent retries and expiry. Web export and native preview build checks are recorded in the delivery notes. No real financial data was changed.
