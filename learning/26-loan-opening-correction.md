# Lesson 26: correct a mistaken loan opening

Use a fictional account in the local preview. Open **Insights → Loans and savings goals → View entries** for the loan. If the opening is its only entry, choose **Review cancellation of opening entry**. Check the displayed principal and which opening account will move. Select **I reviewed the account movement**, then **Confirm opening cancellation**.

For lending, the correction returns the opening amount to that account. For borrowing, it removes the opening amount. The outstanding principal becomes zero, and the original opening and linked correction remain visible. No bank transfer is made. A second confirmation with the same request ID does not move cash twice. The server rejects cancellation after any repayment or interest entry, when the account lacks the money needed to undo borrowing, or when the loan belongs to another user. A cancelled loan cannot receive new repayment or interest entries; record a new loan instead.

The encrypted export is version 11. Restore checks the opening, linked reversal, account movement, principal and absence of later loan activity before inserting it into a reviewed empty same-email destination. Older supported backups still restore. Automated checks use isolated fictional accounts; the OnePlus flow and real-world bank records were not tested.
