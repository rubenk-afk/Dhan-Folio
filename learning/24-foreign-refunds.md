# Lesson 24: reviewed foreign-currency refunds

For an online manual expense from a foreign-currency account, Dhan Folio records the original native cash amount, reporting-currency amount, manual rate and conversion date. A received refund credits the same account in its native currency. The reporting value is allocated from the original purchase value, so a final refund takes any rounding cent left by partial refunds. This is a book-value convention; it does not claim a new bank exchange rate or a separate FX gain or loss.

1. In **Activity → Transaction history**, open a fictional foreign manual expense and choose **Review a received refund**.
2. Read the original purchase and remaining amount in both currencies, the original manual rate and any prior refunds. Enter only the native amount that actually reached the account.
3. Choose **Review refund amount**. The confirmation shows the native account credit, reporting value and both remaining amounts. Confirm only after checking a fictional receipt in this preview.
4. Check the account's native balance and the reporting-currency monthly report. Refunds appear in the cash month; purchase-period cost and budget calculations use the reporting value. The original expense and conversion snapshot stay unchanged.

The server locks the owner and purchase, verifies the original account currency, checks both cumulative limits, recomputes the reporting value, and uses a stable request ID to prevent duplicate credits. It rejects a refund too small to produce a positive reporting cent; combine such native cents with a later receipt. The encrypted backup includes both refund amounts and validates their relationship before an empty-ledger restore. Financial edits to foreign entries remain a separate workflow. No bank payment is made by this app.
