# Lesson 38: re-review an undone statement match

After undoing a mistaken bank statement match, compare the same fictional CSV row again in **Profile → Compare statement CSV**. The row stays **unlinked review required**. If exactly one active, owned ledger entry still matches its account, debit or credit direction, amount and bank date, the review shows that entry's ID, description and current revision. If two entries qualify or the former entry was changed, the review shows no unique candidate.

This is read-only. Comparing does not move cash, relink a row or permit it to be posted as a duplicate. The original fingerprint, target, undo reason and time remain in the backup. A future relink action needs append-only history and a versioned backup change before it can safely update this row.
