# Lesson 34: undo a mistaken bank statement match

A bank row matched to the wrong ledger entry should be corrected without deleting the ledger entry or moving cash again. This workflow changes only the match classification and keeps its original fingerprint as an audit record.

1. Open **Profile → Compare statement CSV** and compare the same fictional bank row again. A linked row appears as **already matched**, with its ledger transaction ID, description and revision.
2. Choose **Review undo of match**. Check the bank row and linked entry, then write a short reason for undoing the link.
3. Choose **Confirm undo without moving cash**. The account balance and transaction count remain unchanged. Repeating the same request returns **already unlinked**; an old review, another user, a stale revision or a different request is rejected.
4. Compare the bank row again. It appears as **unlinked, review required**. Its fingerprint cannot be posted as a new transaction, so an accidental duplicate debit or credit is prevented. The prior target and reason remain in the audit history and encrypted backup.

The unlink is intentionally one-way in this preview. A bank row with an undo record does not automatically become available for posting or rematching. A new correction workflow would need its own explicit review and tests. The referenced ledger entry remains protected against financial edit or trash so its historical audit link and backups remain valid.

The server stores the original match time, unlink time, transaction revision, one-time request ID and reason in the same owner-scoped row. Export format version 14 preserves and validates these fields; versions 4–13 remain readable. No bank feed or real payment is involved. The local tests use fictional accounts; physical OnePlus CSV picking and screen-reader behavior still need a device test.

A statement review opened on an older preview must be compared again after updating, so the server can bind the action to the status the user actually reviewed.
