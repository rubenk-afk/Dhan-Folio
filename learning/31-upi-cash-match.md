# Lesson 31: match a reviewed UPI receipt to a group repayment

This local preview connects a recorded repayment to an existing UPI cash entry. It never initiates a payment or moves the account balance during matching. A confirmed UPI review means that the user reviewed an SMS or notification observation; it does not prove bank settlement. Check the account independently before confirming a match.

## How to use it

1. In **Pay**, review a fictional UPI observation and confirm its account, direction, amount and duplicate status. This creates or links one cash transaction. Do not enter a UPI PIN in Dhan Folio.
2. In **Insights → Shared expenses**, open the group and record the fictional repayment. Its amount and sender/receiver must represent the actual movement.
3. Choose **Match repayment to cash**. The list shows uncategorized manual entries and confirmed UPI entries in the ledger currency with the same recorded amount and direction. UPI entries show the original observation and reference beside the recorded amount so any correction can be checked.
4. Select the entry, check the account and date, tick **I checked this cash entry**, then confirm. Refresh group history to see the linked transaction ID. The account balance must remain unchanged by the match.
5. To correct a wrong link, unlink it in group history. This removes the reporting link without reversing the UPI cash entry or changing the account balance. Review again before matching another entry.

Partial matching and allocating one entry across several repayments remain limited to manual entries. One confirmed UPI cash entry can match one exact repayment. A changed transaction revision, another financial link, another user, mismatched amount/direction, or a missing confirmed UPI review is rejected by the backend. Replaying the same confirmed match is harmless. The matching receipt remains in cash-flow reports and is identified as a reimbursement by its cash-entry month. The backup validator requires the linked confirmed UPI review, exact repayment and a unique cash link before restoring.

Verification used fictional accounts: 175 backend tests, 71 frontend tests, production web export and a local launcher fixture that confirmed one UPI receipt, matched it, rejected duplicate use, and checked that matching and unlinking never moved the balance. On-device SMS, notification delivery and bank settlement were not tested.
