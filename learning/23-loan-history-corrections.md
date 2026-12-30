# Lesson 23: review an older loan entry

Loan events form an immutable history. Correcting a repayment or an actual interest entry adds a linked reversal today; it does not erase the original entry or contact a bank. A repayment reversal restores the principal owed and reverses its account movement. An interest reversal changes the account and interest report, but not principal.

1. Start the local preview and sign in to a fictional account.
2. Open **Insights → Loans and savings goals**, then open a loan's entries.
3. Select **Review reversal of entry #…** below any repayment or interest entry that has not already been reversed. Later entries may remain in the history.
4. Review the exact amount, account and opposite cash movement. Choose **Review and confirm reversal**, then **Confirm reversal**.
5. Check the new linked reversal, current account balance and remaining principal. The correction affects the current cash-report period; the original entry stays visible in its original period.

The backend locks the loan, checks ownership and account balance, and uses a stable request ID so retrying the same confirmation cannot move cash twice. A second reversal of the same entry is rejected. Reversal can also be rejected if the account is archived or has insufficient funds. Backup validation permits one matching linked reversal of an earlier entry and rejects duplicate or invalid links. The isolated tests use only fictional accounts; the OnePlus flow is still unverified.

If the **opening** itself was mistaken and it has no later loan activity, use the separate [opening correction walkthrough](26-loan-opening-correction.md).
