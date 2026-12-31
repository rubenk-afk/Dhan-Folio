# Lesson 35: reviewed foreign-currency financial correction

Open **Activity → Transaction history** and choose a fictional, active manual foreign income or expense. Choose **Review foreign amount, account or rate correction**. Enter the actual native amount, reporting-currency amount, explicit manual rate and its date, then select an active account in the original native currency. Review the old and new cash movements and confirm. The transaction date and category stay fixed. Reports and budgets recalculate from the reporting amount; account balances move in their native currency.

The server checks the original revision, ownership, exact amount × rate rounding, rate date, account currency and balances. A repeated confirmed request cannot move cash twice. A stale screen, refunded/shared/recurring/statement-linked entry or any account with reconciliation history is rejected. This correction is online only, and it does not fetch or guess exchange rates. Refresh the entry after an uncertain connection before attempting another edit. Do not test with real financial data.

Local fixture checks cover successful account/rate corrections, replay and stale requests, owner and currency rejection, refunds, reports and backup snapshot validation. Phone behavior remains unverified until the OnePlus debugging connection is available.
