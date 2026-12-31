# Lesson 36: correct a loan opening after activity

In **Insights → Loans and savings goals → View entries**, choose **Review opening amount correction** for an active fictional loan. Enter the corrected principal and inspect the original and new principal, outstanding amount, and signed movement in the original account. Confirm only if that difference really needs recording. This is a bookkeeping correction; the app makes no bank payment.

The original OPEN, repayment and interest entries stay immutable. A new ADJUST event records the difference at confirmation time. The server checks the previous principal and last reviewed event ID as revisions, a one-time request ID, account ownership and currency, current balance, outstanding principal, and the largest repayment previously recorded. It rejects a stale screen, cancelled loan, negative balance or a new principal below historical repayments. The correction is online only.

Encrypted backup inner version 15 retains the ADJUST event and validates its direction, amount, original account, event order, loan totals and final account balance. Older supported versions remain restorable. Local tests use fictional accounts; the OnePlus workflow is still unverified.
