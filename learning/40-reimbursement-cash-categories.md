# Lesson 40 · Cash-month repayment categories

Monthly reports now show a separate category breakdown for **matched** group repayments received and paid. It uses the cash entry's month. It is informational: these amounts already appear in cash income or spending and are not added again to category budgets, rollover, or personal cost. Personal share continues to follow the purchase month and the owner's split.

The report labels a repayment with a category only when every active bill in its group has an explicit expense category and those categories agree. A linked purchase category takes precedence over its bill category; a conflicting pair is unallocated. A missing or mixed category leaves the repayment **unallocated**. This is deliberately conservative because a settlement does not identify the exact bill it pays. Multiple settlements allocated to one cash entry are counted once each at their own exact amount; they do not create cash again.

For example, a fictional ₹60 meal in December may have a ₹40 friend repayment matched to an existing January income entry. The January cash report shows ₹40 received, and can label it Meals if all active bills in that group have that category. December's purchase and personal-share calculations remain in December. If another uncategorized bill is added to the group, the January ₹40 is shown as unallocated, with the cash total unchanged. Unlinking the match removes it from the repayment breakdown; the income entry remains in the ledger.

This does not allocate a mixed-group settlement across bills or retroactively change category budgets. Those need an explicit per-bill settlement allocation workflow and a separate reviewed financial rule; the app does not guess a split.
