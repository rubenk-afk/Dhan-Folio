# Lesson 6 · Transaction categories and monthly budgets

## 1. Open your ledger

Double-click **Start Lesson 6.command**. Open [Dhan Folio](http://127.0.0.1:8081) in the browser you used for Lesson 5. This launcher uses the same profiles, sessions and MySQL ledger as Lessons 4 and 5. Keep one launcher running at a time. On a new Mac, follow [the setup guide](../auth/README.md) first. For the example, use a fictional INR ledger with at least ₹25.50 in Cash.

## 2. Create a category

From the dashboard choose **Categories and budgets → Create category**. Enter **Campus meals**, select **EXPENSE** and save. You can also create income categories, such as **Tutoring**. Each category belongs to your user. Its type determines which transactions can use it. Transfers move money between accounts and have no category picker.

## 3. Set this month's limit

Find **Campus meals** and choose **Set monthly limit**. Enter **100.00** and save. Check the selected year and month. A new category starts with ₹0.00 spent and ₹100.00 remaining. Each expense category can have one limit per month. Use **Edit limit** to change it. **Previous month** and **Next month** show independent calendar months, using the backend's Asia/Kolkata time zone. This lesson uses PennyPilot's existing monthly model with no automatic rollover.

## 4. Record a categorized expense

Choose **Back to dashboard → Expense**. Enter **Lunch**, amount **25.50**, select **Cash** and choose **Campus meals**. Save once, then open **Categories and budgets** again. With no other activity in that category this month, you should see the following values.

| Limit | Net spent | Remaining | Used |
| ---: | ---: | ---: | ---: |
| ₹100.00 | ₹25.50 | ₹74.50 | 25.50% |

The purchase reduces Cash by ₹25.50. Creating or editing its budget changes only the spending plan. If the figures are hidden, use the dashboard eye control before opening budgets.

## 5. Categorize an existing transaction

Open **Transaction history** and select an expense. Choose **Assign Campus meals**. Assignment takes effect immediately. **Remove category** makes the transaction uncategorized. The **Save changes** action applies edits to the description, merchant and note. Return to budgets to see the recalculated spending for the transaction's original month. Assigning a category changes neither the transaction amount nor the account balance.

## 6. Explore overspending, refunds and archiving

- Change the limit from **100.00** to **20.00**. With the lunch purchase still assigned, remaining becomes **−₹5.50** and usage becomes **127.50%**.
- The backend calculates net spending as categorized gross expenses less linked refunds received during the selected month. For example, a **₹5.50** refund in that same month brings net spending to **₹20.00** and remaining to **₹0.00**. The automated exercise records this refund through the existing refund API.
- Choose **Edit category** to rename it. Its existing transactions and budgets follow the same category ID. Choose **Archive category → Confirm archive** to remove it from new assignments. Existing budgets retain their spending history. Archiving is final in the current interface.

## 7. Follow a request through the code

| Action | Request under `/api` | What Spring does |
| --- | --- | --- |
| Create or list active categories | POST or GET `/categories` | Uses the signed-in user's categories |
| Rename or archive | PATCH or DELETE `/categories/{id}` | Updates the category while retaining its ID |
| Categorize a new transaction | POST `/transactions` with `categoryId` | Checks ownership and type, then posts the transaction |
| Assign or remove later | PATCH or DELETE `/transactions/{id}/category` | Updates the category reference |
| Set a limit | POST `/budgets` | Validates the expense category, month and positive two-decimal limit |
| Read a month | GET `/budgets?year=2026&month=12` | Aggregates categorized expenses and refunds for that month |
| Change a limit | PATCH `/budgets/{id}` | Saves a new limit for the same category and month |

The React Native screen in `mobile/BudgetManager.js` sends the selected month to Spring. `BudgetService.java` calculates spending and remaining amounts with `BigDecimal`. The response includes exact decimal strings so the screen can display the backend's result directly. `mobile/Connected.js` handles category selection on new entries, and `mobile/LedgerManager.js` handles later assignment.

## 8. Repeat the verification

While Lesson 6 is running, open a second Terminal in the project folder and run the following commands. The smoke test creates a fictional user in the local lesson database.

```sh
cd mobile
npm test
node tests/budget-smoke.cjs
```

The live exercise checks categorized posting, assignment and removal, duplicate budgets, income-category rejection, monthly isolation, overspending, partial refunds and archiving. It also checks the ledger total after the purchase and refund. Stop the launcher with **Control+C** to close the local services.
