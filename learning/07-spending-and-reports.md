# Lesson 7 · Spending analytics and monthly reports

## 1. Open the report

Double-click **Start Lesson 7.command** and keep its Terminal window open. Visit [Dhan Folio](http://127.0.0.1:8081) in the same browser as Lesson 6. The launcher reuses your saved session and ledger. On a different Mac, follow [the setup guide](../auth/README.md) first. Run one lesson launcher at a time.

Choose **Monthly report** on the dashboard. It opens the current calendar month in **Asia/Kolkata**, the same time zone as budgets. Use **Previous month**, **Next month**, or **Refresh report**. The month label stays with the last successfully loaded data if a request fails.

## 2. Reproduce a small example

Use a fresh fictional INR ledger if you want to match the exact totals below. Start with Bank ₹5,000 and Cash ₹250. In an existing ledger, these entries will add to whatever activity you already recorded.

1. From the dashboard record **Income** of **₹100.00** into Bank for tutoring.
2. In **Categories and budgets**, create an expense category called **Meals**. Record a **₹25.50** lunch from Cash and select Meals. Under **Transaction history**, open lunch, enter **Canteen** as the merchant and save.
3. Record another **₹10.00** expense from Cash. Leave its category and merchant blank.
4. Record a **₹50.00 transfer** from Bank to Cash. Open **Monthly report**. You should see **₹100.00 income**, **₹35.50 gross spending**, **₹0.00 refunds**, **₹35.50 net spending** and **₹64.50 net savings**. The account total is **₹5,314.50**. Opening balances contribute to the account total. Only activity during the month contributes to cash flow.

## 3. Read the spending breakdown

The category list ranks Meals at **₹25.50** and Uncategorized at **₹10.00**. The merchant list shows Canteen and Unknown merchant. Both lists describe the same purchases from different angles. Adding the lists together would count each purchase twice.

If you change a transaction's category or merchant in history, open the report again to see the updated grouping. Hiding amounts on the dashboard masks the amounts and savings rate in the report too.

## 4. Understand refunds and savings

The automated exercise also posts a **₹5.50 partial refund** through the existing refund API. It uses its own fictional user. Here is how the result changes.

| Metric | Calculation | After the refund |
| --- | --- | ---: |
| Income | Posted income during the month | ₹100.00 |
| Gross spending | ₹25.50 lunch + ₹10.00 other expense | ₹35.50 |
| Refunds received | Refund credited during the month | ₹5.50 |
| Net spending | Gross spending less refunds | ₹30.00 |
| Net savings | Income less net spending | ₹70.00 |
| Savings rate | Net savings divided by income, multiplied by 100 | 70.00% |

Expenses and income use the transaction's effective date. Refunds count in the month received and reduce net spending in the original purchase's category and merchant group. A later refund can make a group's monthly net spending negative. Transfers between your accounts have no effect on these figures. A month with zero income shows an unavailable savings rate. This report uses cash flow and the ledger's own currency.

## 5. Compare months and save a copy

Read **Monthly trend** for income and net spending across the six months ending with your selection. The earliest supported period is January 2000. An empty month shows zero cash flow. To compare the same category across months, use the month controls.

Select **Download report** in the web app to save a plain-text file, or **Share report** on Android to open the system share sheet. The file includes the period, currency, totals, rankings and trend. If amounts are hidden, use the dashboard eye control to reveal them before exporting.

## 6. Trace the request

1. `mobile/MonthlyReport.js` sends `GET /api/analytics/report?year=2026&month=12` through the existing session-aware API client.
2. `AnalyticsController` takes the user ID from the authenticated session. `AnalyticsService.report` calls the existing summary, category, merchant and trend calculations inside one repeatable-read MySQL transaction. All sections describe the same snapshot of the ledger.
3. Spring calculates the savings rate only for positive income. It returns money as fixed two-decimal strings so JavaScript can show the exact values.
4. The app renders the response. `mobile/reportText.js` formats that same response for export, so an export corresponds to the month currently on screen.

## 7. Verify it yourself

While Lesson 7 is running, open a second Terminal in the project folder and run the following commands.

```sh
cd mobile
npm test
node tests/report-smoke.cjs
```

The live smoke test creates its own verified fictional user, posts the example activity, and compares the monthly report to the dashboard. It checks rankings, refund treatment, transfer exclusion, six-month order, a zero-income month, invalid input, unauthenticated access, and exported text. Stop the launcher with **Control+C** when you finish.
