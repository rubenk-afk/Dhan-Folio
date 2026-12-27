# Lesson 5 · Manage accounts and transactions

## 1. Open your ledger

Double-click **Start Lesson 5.command** and open [Dhan Folio](http://127.0.0.1:8081). Run one lesson launcher at a time. Lesson 5 reads the same private `.lesson4` directory as Lesson 4. Open the same browser and address to resume a remembered session. If you unpacked the project on another Mac, follow [the setup guide](../auth/README.md) first.

For the exercise, use a fresh fictional user with **INR**, **Bank ₹5,000.00** and **Cash ₹250.00**. Register in a private window if you already have a ledger. Read the code in [the local test inbox](http://127.0.0.1:8025). Your opening total should be **₹5,250.00**. If you use an existing ledger, apply the changes below to its own starting balances.

## 2. Create and manage a wallet

Select **Add account**, name it **Campus wallet**, choose **Wallet**, enter **0.00** and save. Select **Manage accounts**, then select the wallet. Edit the name or provider and save. The provider is an optional label, such as the institution's name.

Open the wallet again, choose **Archive account**, then **Confirm archive**. Choose **Show archived accounts**, select the wallet and choose **Restore account**. Return to the dashboard. Archiving removes an account from the active list while preserving its records. The server requires a zero balance. When you genuinely move remaining funds to another account, record that transfer first.

## 3. Record three movements

Create each entry from the dashboard. Give it the description in the first column. After each save, check the account balances.

| Entry | Choose | Bank | Cash | Ledger total |
| --- | --- | ---: | ---: | ---: |
| Starting point | Opening balances | ₹5,000.00 | ₹250.00 | ₹5,250.00 |
| Tutoring | Income of ₹100.00 to Bank | ₹5,100.00 | ₹250.00 | ₹5,350.00 |
| Lunch | Expense of ₹25.50 from Cash | ₹5,100.00 | ₹224.50 | ₹5,324.50 |
| ATM withdrawal | Transfer ₹200.00 from Bank to Cash | ₹4,900.00 | ₹424.50 | ₹5,324.50 |

Income increases one account. An expense decreases one account. A transfer debits and credits equal amounts in one database transaction, so the total stays the same. The app assigns each submission a request ID. If a save is unconfirmed, **Retry save** uses that same ID so the backend can recognize a repeat.

## 4. Find and edit a posted entry

Select **Transaction history**. Search for **Lunch** or **EXPENSE**, then open the entry. Change the description to **Campus lunch**, enter **Canteen** as the merchant, add a note and save. Search for **Canteen** to find the updated row. Return to the dashboard and verify the total is still **₹5,324.50**.

The history screen loads your full transaction list, including entries older than the dashboard's 20 most recent. Search runs on the device. The app follows the existing backend's editing rules. Description, merchant and note are editable here. The amount, direction and participating accounts remain fixed after posting. This lesson targets a personal ledger and uses the existing unpaginated list endpoint.

## 5. Trace an action through the code

1. `mobile/Connected.js` opens the creation form or the management screen. The create flow validates an amount with up to two decimal places.
2. `mobile/LedgerManager.js` reads active accounts, archived accounts or transaction history. It sends only editable fields when you save.
3. `mobile/api.js` attaches the Lesson 4 access token. Spring reads the user ID from the verified session and scopes each request to that user.
4. `AccountController` and `TransactionController` delegate to the existing account and transaction services. MySQL commits the change. The list reloads after a save, and returning to the dashboard fetches the latest balances.
5. Account and transaction responses include `exactBalance` and `exactAmount` as decimal strings. The management screen displays those strings to preserve cents.

| Operation | Endpoint under `/api` |
| --- | --- |
| Create or list active accounts | POST or GET `/accounts` |
| Edit or archive an account | PATCH or DELETE `/accounts/{id}` |
| List archived accounts or restore one | GET `/accounts/archived` or POST `/accounts/{id}/restore` |
| Record income, expense or transfer | POST `/transactions` |
| List history or read one entry | GET `/transactions` or GET `/transactions/{id}` |
| Edit a posted entry's details | PATCH `/transactions/{id}` |

## 6. Run the exercise as a test

With the Lesson 5 launcher running, open a second Terminal in the project folder and run the following commands. The smoke test creates a separate fictional user in the local lesson database.

```sh
cd mobile
npm test
node tests/management-smoke.cjs
```

The smoke test checks archive and restore, the funded-account restriction, duplicate submission handling for all three posting types, saved transaction details and the exact final bank, cash and combined balances. Stop the launcher with **Control+C** when finished.
