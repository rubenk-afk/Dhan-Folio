# Lesson 8 · Shared expenses, bill splitting and group settlements

## 1. Open the group ledger

Double-click **Start Lesson 8.command**. Open [Dhan Folio](http://127.0.0.1:8081) in the browser you used for Lesson 7 and choose **Shared expenses**. Run one launcher at a time. The app reuses your saved login, accounts, ledger currency and lesson database. On another Mac, follow [the setup guide](../auth/README.md) first.

Groups and friends are records in your own ledger. Creating a friend requires only a display name. The action sends no invitation or payment request.

## 2. Create a group and add people

Enter **Study trip** under **New group name** and choose **Create group**. You are included as **You**. Enter **Asha**, choose **Create friend**, then **Add Asha**. Repeat for **Dev**. A friend already in your ledger can be added directly. Check the Members line before entering a bill.

## 3. Enter a real purchase once

For this INR example, suppose you paid **₹100.00** cash for lunch. From the dashboard, record a personal **Expense** of ₹100.00 from Cash called **Lunch**. This updates Cash and your monthly report. Return to **Shared expenses → Study trip → Split a bill**.

Enter **Lunch** and **100.00**. Choose **You** as payer. Matching personal expenses appear under **Link an existing personal expense**. Select the Lunch transaction, checking its ID if several purchases have the same description and amount. You can also track a group bill without linking a purchase. When a friend paid, choose that person as payer.

## 4. Choose who shares the bill and how

Keep all three people selected for the example. The payer and the people sharing the cost are separate choices. Someone can pay for the group and have no personal share.

| Split method | Enter for each selected person | Example on ₹100.00 |
| --- | --- | --- |
| Equal | No individual amounts | ₹33.34, ₹33.33, ₹33.33 |
| Exact amounts | Each person's amount in ledger currency | ₹10.00, ₹20.00, ₹70.00 |
| Percentages | Positive percentages adding to 100 | 10%, 20%, 70% |
| Weights | Positive relative weights | 1, 2, 7 gives ₹10.00, ₹20.00, ₹70.00 |

Select **Equal** and **Save bill**. PennyPilot calculates shares on the server. For an equal split it divides into whole paise, then gives leftover paise to the earliest selected participants in the displayed order. In this example You appears first. Open the saved bill in the group's **Bills** section to read each share. The linked purchase has already reduced Cash once.

## 5. Read the balances

| Person | Paid | Share | Group balance |
| --- | ---: | ---: | ---: |
| You | ₹100.00 | ₹33.34 | +₹66.66 |
| Asha | ₹0.00 | ₹33.33 | −₹33.33 |
| Dev | ₹0.00 | ₹33.33 | −₹33.33 |

A positive balance is money owed to that person. A negative balance is what they owe. All three balances sum to zero. With several bills or payers, the backend calculates suggested payments from the combined group balances.

## 6. Record repayments as they happen

After Asha actually pays you ₹20.00, select **Record Asha → You**, enter **20.00**, and choose **Confirm repayment**. You are now owed ₹46.66. Asha still owes ₹13.33 and Dev owes ₹33.33. Record each remaining payment when received. The group then shows **No repayments outstanding**.

A settlement records an observed repayment in the group ledger. It neither moves money through a bank nor automatically posts a personal cash entry. Partial payments are allowed. The server checks the outstanding debt and caps each repayment accordingly. Each submission has a request ID so retrying the same repayment records it once.

To connect a repayment to money already recorded in your account, first add an **uncategorized manual income** entry when a friend pays you, or an **uncategorized manual expense** when you pay a friend. Check the actual account separately. In the group, choose **Match existing cash entry**, select an entry of the exact amount and direction, review its date and account, tick **I checked this cash entry**, then select **Confirm match**. Matching changes no account balance; it labels the existing movement once. The monthly cash report lists matched receipts and payments in the cash entry's month, already included in its income or spending figures. Personal cost keeps the original bill's owner share and excludes a matched outgoing repayment so that payment is not counted twice. An unmatched group repayment never appears as cash. UPI captures, categorized, refunded, shared, recurring and already-matched entries cannot be linked through this workflow.

## 7. Correct a mistake

Show amounts on the dashboard before reviewing a cash match. The matching control stays disabled while amounts are hidden.

To reverse a recorded payment, first **Unlink cash entry** if it was matched, then choose **Void repayment** and confirm. Unlinking or voiding never reverses the actual account movement; correct that entry separately after reviewing the ledger. The amount becomes outstanding again. To reverse a bill, choose **Void bill**, then confirm. The backend protects bills from being voided while active settlements exist in the group. Review and reverse affected repayments before correcting a settled group. Voiding a group bill preserves the separate personal purchase.

Use **Refresh group** after a network interruption. If a bill save was unconfirmed, check Bills before entering it again. A standalone bill has no automatic duplicate-submission key.

## 8. Trace the implementation

`mobile/GroupBook.js` sends requests through Lesson 4's authenticated API client. The backend identifies the ledger owner from the verified session. Amounts returned for display include exact two-decimal strings.

| Action | Request under `/api` | Backend responsibility |
| --- | --- | --- |
| Create friends and groups | POST `/friends`, POST `/groups` | Store the owner's people and groups |
| Add a member | POST `/groups/{id}/members` | Validate group and friend ownership |
| Save or list bills | POST or GET `/groups/{id}/expenses` | Validate payer, shares and optional personal expense link |
| Read balances | GET `/groups/{id}/balances` | Combine paid amounts, shares and settlements, then suggest repayments |
| Record or list repayments | POST or GET `/groups/{id}/settlements` | Validate outstanding debt and recognize a repeated request ID |
| Reverse a record | DELETE the expense or settlement URL with its record ID | Apply the backend's void rules and recalculate balances |

## 9. Repeat the verification

With Lesson 8 running, open another Terminal in the project folder. The live test uses its own fictional user and group.

```sh
cd mobile
npm test
node tests/group-smoke.cjs
```

The exercise checks all four split modes, a friend as payer, rounding, a linked purchase, partial and full settlements, duplicate repayment submission, overpayment rejection and reversals. It compares the final personal ledger total with the expected single debit. When finished, stop the launcher with **Control+C**.
