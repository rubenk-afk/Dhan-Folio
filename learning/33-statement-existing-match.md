# Lesson 33: match a bank statement row to an existing ledger entry

A bank statement often describes a payment differently from Dhan Folio. When a bank row appears to be the same cash movement as an existing entry, posting it again would move the account balance twice. This workflow saves a reviewed link instead of creating a transaction.

1. Open **Profile → Compare statement CSV**. Choose a fictional UTF-8 CSV file or paste fictional rows. Map the columns and the date/direction convention explicitly, then inspect the local preview.
2. Choose the ledger account and compare on the server. A unique row with the same date, account, direction and amount as one active transaction appears as **possible match**. Its existing transaction ID, description and revision are displayed. Similar wording alone does not decide the match.
3. Check the actual account independently. Choose **Review match to existing entry**, compare the bank row and ledger entry, then choose **Confirm match without posting**. The account balance and transaction count do not change.
4. Compare the same file again. The row now says **already matched**. Replaying the same confirmation returns the same result. A differently worded row pointing to that transaction is blocked as ambiguous, and a stale transaction revision or another user's review cannot be confirmed.

The server stores a stable per-account row fingerprint and match kind. It serializes confirmations for the owner and rechecks both the saved review and current transaction before writing. The linked transaction cannot be financially edited or moved to trash. Encrypted export version 13 introduced the match kind and version 14 adds reviewed undo history. Restore validates owner and account links; versions 4–13 remain readable. A mistaken match can now be undone through [Lesson 34](34-statement-match-undo.md). The row stays blocked from posting.

The bank statement comparison remains a user review, not an automatic bank feed or proof that a UPI payment settled. All automated checks use fictional local data. Physical OnePlus file picking and real bank formats remain unverified.
