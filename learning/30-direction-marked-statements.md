# Lesson 30: review amount and direction columns

Use a fictional CSV statement in **Profile → Compare statement CSV**. Some statements show a positive amount in one column and `DR` or `CR` in another. Choose the account, select or paste the CSV, then select **Review CSV columns → Amount and direction marker columns**. Map date, description, amount and direction to four different columns. Choose the exact printed label pair and which label means money leaving or entering the selected account. Supported pairs are `DR`/`CR` and `DEBIT`/`CREDIT`, in either direction. The app accepts case changes and spaces around a label, but does not guess an unknown marker.

Choose the printed date format, then **Preview mapped rows**. Check several money-out and money-in rows before **Confirm mapping and compare on server**. The preview converts each amount to a positive debit or credit. A negative amount, zero, currency symbol, extra decimal places, unknown label, reused column or uneven row is rejected. If the mapping changes, preview again. Comparison changes no balance; only explicitly selected unmatched rows can be posted after a separate confirmation.

The original separate debit/credit and signed-amount layouts remain available. Local tests and an isolated fictional signed-in server flow passed. A real bank format, physical OnePlus file picker and bank settlement remain unverified.
