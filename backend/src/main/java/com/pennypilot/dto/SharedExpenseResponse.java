
package com.pennypilot.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record SharedExpenseResponse(

        Long id,
        Long groupId,
        String title,
        String description,
        BigDecimal amount,

        Long paidByFriendId,
        String paidByName,

        Long sourceTransactionId,

        Instant spentAt,
        Instant createdAt,
        boolean voided,

        List<SharedExpenseSplitResponse> splits,
        String splitMode,
        Long categoryId,
        String categoryName

) {
    public String getExactAmount() { return amount.setScale(2).toPlainString(); }
}
