
package com.pennypilot.dto;

import java.math.BigDecimal;

public record SharedExpenseSplitResponse(

        Long id,
        String participantKey,
        Long friendId,
        String participantName,
        BigDecimal amount

) {
    public String getExactAmount() { return amount.setScale(2).toPlainString(); }
}
