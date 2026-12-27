# Lesson 1 · Where did the ₹500 go?

**Goal** — Distinguish account balances from income and spending. Practice reading a Java method, predicting a result, and checking it in a React Native screen.

## 1. Predict the last row

You start with ₹5,000 in the bank. That is money you already had. It sets the opening balance and adds nothing to this period’s income.

| Event | Bank | Cash | Combined |
| --- | ---: | ---: | ---: |
| Open the account | ₹5,000.00 | ₹0 | ₹5,000.00 |
| Receive ₹2,500 | ₹7,500.00 | ₹0 | ₹7,500.00 |
| Spend ₹825.50 | ₹6,674.50 | ₹0 | ₹6,674.50 |
| Withdraw ₹500 | ? | ? | ? |

Open the practice dashboard. Check how much money is in each place. The ₹500 withdrawal moves money from bank to cash. It leaves total spending at ₹825.50.

## 2. Read the Java

Open [Ledger.java](lesson1-backend/src/main/java/dev/dhanfolio/Ledger.java). The method called summarize takes a currency and a collection of entries. It returns a Totals record containing four numbers. Find this branch inside the switch.

```java
case TRANSFER -> { bank -= amount; cash += amount; }
```

The shorthand bank -= amount means bank = bank - amount. Look at the next statement. The same amount goes back into cash. Neither income nor spent changes.

We use whole paise in this example. ₹825.50 becomes 82550. That lets both Java and JavaScript use exact integer arithmetic for the supported amounts. The screen divides by 100 for display.

## 3. Try it yourself

1. In the initial INR example, choose **Transfer**, enter **200**, name it **ATM**, then save. Predict all four numbers before saving.
2. Choose **Expense**, enter **74.50**, name it **Tea**, then save.
3. Edit Tea, move it to trash and restore it under **View all → Trash**. Watch what happens to total spending each time.
4. Tap **INR**, enable USD, then tap its name. Explain why a dollar account starts at zero even though your INR balance is positive.

<details>
<summary>Check your figures</summary>

The initial bank balance after the sample withdrawal is ₹6,174.50, with ₹500 cash. After ATM, bank is ₹5,974.50 and cash is ₹700. Combined money is still ₹6,674.50. After Tea, bank is ₹5,900, cash is ₹700, total spending is ₹900 and the combined balance is ₹6,600. Trashing Tea reverses ₹74.50. Restoring it applies that amount exactly once.

</details>

## 4. First coding exercise

Open [LedgerTest.java](lesson1-backend/src/test/java/dev/dhanfolio/LedgerTest.java). Add a test named twoWithdrawalsKeepTheSameTotal. Start with only the opening balance, transfer ₹200 and then ₹300, and assert the final bank, cash, income and spending values. Run ./mvnw test inside learning/lesson1-backend.

Hint — The test helper row(TRANSFER, INR, 20000) represents ₹200. Think about why a test that checks only the combined balance could miss a bug that ignores transfers entirely.
