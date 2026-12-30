# Allocate one recorded cash entry across group repayments

This Lesson 11 extension classifies money that was **already** recorded in Activity. It does not debit, credit or send money when you allocate or unlink it.

1. Record a fictional shared bill and at least two repayments in one group. The group balances show the remaining debt after each repayment.
2. Record one uncategorized manual income entry if friends repaid you, or one uncategorized manual expense entry if you repaid them. Use an account in your ledger currency. Its amount must cover the selected repayments.
3. In **Groups → Repayments**, choose **Allocate one cash entry across repayments**. Select the cash entry. The screen shows the group's debt still owed after recorded repayments, the cash entry's full amount, any amount already allocated in your other groups, and the remaining available amount.
4. Select at least two unmatched repayments of the matching direction. Review their individual amounts, the selected total and the cash amount left afterward. Check the review box, then confirm. The server rechecks account ownership, transaction revision, direction, remaining cash and every repayment in one database transaction.
5. Reopen the group to see each linked repayment. **Unlink cash entry** removes only that classification. It does not reverse the actual cash entry or the group repayment. Unlink every allocation before editing or trashing its cash entry.

The cash-flow report keeps the full bank entry in the month it occurred. Its reimbursement line includes only the amounts allocated to group repayments; any unallocated remainder stays ordinary cash income or expense. Personal-share spending excludes an allocated owner repayment because the underlying bill already counted that share. Group debt changes when a repayment is recorded, not when a cash entry is allocated.

The server locks the user and cash entry while allocating, prevents the sum of all linked repayments across groups from exceeding the cash entry, and accepts an exact replay without another cash movement. It rejects stale revisions, duplicates, wrong direction, other users' records, deleted or categorized entries, foreign-currency entries, and entries already used for refunds, shared bills, UPI reviews or recurring occurrences. Encrypted backup export version 10 preserves the links; restore validates the sum, direction, ownership and ledger balances before writing into an empty same-email account.

This is manual classification. It does not verify a bank statement or UPI settlement. A physical OnePlus update and recovery drill remain to be checked.
