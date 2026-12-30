# Lesson 32: replace a recurring schedule with history

Use a fictional ledger. In **Insights → Recurring transactions and reminders**, pause a plan that has already recorded or skipped a due date. Select **Replace schedule**, enter the new terms and a first due date at least as late as the old plan's next due date, then review the amount, account, category, frequency and automatic setting. Confirming creates a separate **paused** successor. It does not post cash. Inspect the new plan and resume it separately when ready.

The predecessor retains its occurrence history and cannot resume. The server checks ownership, an unchanged plan revision, a paused predecessor with history, a new request ID, and a single successor per predecessor. Replaying the same request returns the same successor. The new plan cannot begin before today or the predecessor's unprocessed next date. Recorded cash entries are never moved by this action. The replacement still uses only active accounts in the ledger currency.

Encrypted export version 12 retains the link between plans. Restore to a reviewed same-email empty ledger validates the predecessor, link uniqueness, dates and cycles before remapping both IDs. Older supported backups still restore.

Automated tests use fictional accounts and cover owner isolation, early-date rejection, replay, a second-successor conflict, predecessor resume rejection, unchanged balance and history, and a single subsequent cash posting. The isolated signed-in web flow checks the API through the local lesson launcher. Phone notification delivery and the OnePlus update remain unverified until tested on the device.
