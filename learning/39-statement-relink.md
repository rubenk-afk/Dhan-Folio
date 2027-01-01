# Lesson 39: relink an undone bank statement match

In **Profile → Compare statement CSV**, compare a fictional row whose previous match was undone. If the server finds exactly one current active owned entry with the same account, debit or credit direction, amount and bank date, choose **Review relink**. Read the bank row and current ledger entry, then explicitly confirm. No account balance changes. The row stays protected from duplicate posting.

The server checks the review token, latest transaction revision, ownership, unique candidate and the row's unchanged unlink state. The request ID makes replay idempotent. A new append-only event stores the former and current transaction IDs, reviewed revision, time and request ID; the first match and undo details remain in the statement row. Encrypted export version 16 validates and restores the links into a disposable empty same-email ledger.

This preview permits one relink per undone row. A second undo/relink cycle is blocked rather than overwriting its first audit history. If two ledger entries could fit the row, the server offers no relink. Confirm only with fictional records during local testing; this is not bank settlement proof.
