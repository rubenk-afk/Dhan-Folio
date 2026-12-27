# Five-tab preview

The signed-in app and the fictional practice ledger now share the five-tab structure from the project brief.

| Tab | Current content |
| --- | --- |
| Home | Balances, accounts, recent activity and quick actions |
| Activity | Full transaction history and editing |
| Pay | UPI review and a transfer entry point |
| Insights | Monthly report, budgets and shared expenses |
| Profile | Accounts, add account, personal details, session controls, categories and shared expenses |

The practice ledger uses the same navigation for a preview. Its Pay, Insights and Profile tabs explain which features require sign-in. Practice entries remain local fictional data.

Start `Start Lesson 9.command`, open `http://127.0.0.1:8081`, and choose **Open practice ledger offline** to explore without creating an account. Use **Sign in** to see the connected version. The visual style still follows the warm paper palette from the brief.

Navigation is implemented in `mobile/TabBar.js`, `mobile/Connected.js`, and `mobile/App.js`. The selected tab changes the screen while the bottom bar remains visible. The JavaScript test suite and web and Android bundles were built after this change. The Android native UPI listener still needs the NDK and a phone test.

Profile now opens a menu before its editable settings. Back from a report, budget or account screen returns to the tab that opened it. Activity offers Add expense and Add income. Home includes View all for transaction history. The tab bar announces the selected tab to accessibility tools and is disabled while a new entry or profile edit is open. Returning Home refreshes balances.

Validation covers the existing 11 JavaScript tests and fresh web and Android JavaScript exports. Device interaction and native UPI compilation remain open.
