# Lesson 27: select and review a statement CSV file

Use a fictional CSV file for this local preview. Open **Profile → Compare statement CSV**, choose the account, then choose **Choose CSV file**. The file must end in `.csv`, contain UTF-8 text, and be no larger than 1 MB. A selected file is read locally into the statement box; it is not uploaded or posted by selection. You can still paste or edit the CSV instead.

Select **Review CSV columns**. Assign four different columns to date, description, debit and credit. Debit means money leaving the chosen account; credit means money entering it. The app does not guess a sign from one ambiguous amount column. Select **Preview mapped rows** to check dates and amounts, then **Confirm mapping and compare on server**. This sends only the validated rows for a temporary duplicate and match review; it leaves the ledger unchanged.

Only unmatched rows can be selected for posting. Read the account, amount, direction, date and optional category before **Confirm selected rows as transactions**. Matched, ambiguous and previously posted rows stay blocked. When the chooser reports cancellation, the current review remains unchanged. An invalid newly chosen file clears the previous review so it cannot be confirmed by mistake.

Automated tests cover bounded file reading, rejection cases, mapping and server review using fictional data. The web export and Android release build compile this screen. The physical OnePlus file chooser and bank-specific CSV formats still need a disposable on-device check. Never use a real bank statement for this test.
