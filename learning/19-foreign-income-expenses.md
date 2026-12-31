# Lesson 19 · Foreign-currency income and expenses

An account keeps its own currency. Each supported foreign income or expense stores **two actual figures**: the amount that moved in the account's currency and the two-decimal ledger-currency amount used by reports and category budgets. A dated, explicitly entered manual rate connects them. The server checks `native amount × ledger per native unit`, rounded half-up to two decimals, against the entered ledger amount. It never uses a later dashboard valuation rate or guesses a market rate.

## Try it with fictional data

1. Start Lesson 11 and sign in to a disposable local account. Add a USD account with USD 10.00 opening balance.
2. On Home, choose **Expense**, select that USD account, enter USD 2.00 as the amount, INR 160.50 as the ledger amount, INR 80.25 per USD as the manual rate, and a rate date no later than the transaction date. Choose a category if useful. Save while online.
3. The USD account should become USD 8.00. Activity shows both amounts. Insights and the category budget use INR 160.50. Home's current estimated value uses the separate dated valuation rate, if one has been entered; it does not change the expense snapshot.
4. Try the same request again after an uncertain reply. Its request ID must prevent a second debit. Try INR 160.51 for that rate: the server rejects it without changing cash or reports.
5. In Activity, review trash and restore with fictional data. Trash adds USD 2.00 back once; restore deducts it once. Category and description edits work, but changing a foreign amount, account or rate requires trash followed by a new reviewed entry.

The new foreign entry is saved **online only**. If the connection fails, the app leaves the same request ID available to retry or review after reconnecting; it does not place a foreign amount into the older offline queue. Reviewed refunds for online manual foreign expenses are supported using the original purchase conversion snapshot; see [foreign refunds](24-foreign-refunds.md). Matched shared expenses, recurring plans, CSV posting, UPI confirmations and foreign account transfers have separate rules. Linking a foreign entry directly to a shared payment is still unsupported. Normal ledger-currency entries and their offline queue are unchanged.

The current export format is version 15. The encrypted backup includes the native amount, currency, rate and rate date; restore validates the arithmetic, account ownership and final native balances before inserting. Older supported backup versions remain readable. No authentication secrets or private keys are exported. A physical phone restore still needs a recovery drill on a disposable account.
