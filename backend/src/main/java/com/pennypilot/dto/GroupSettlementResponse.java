
package com.pennypilot.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record GroupSettlementResponse(

        Long id,
        Long groupId,

        UUID clientRequestId,

        Long fromFriendId,
        String fromName,

        Long toFriendId,
        String toName,

        BigDecimal amount,
        String note,

        Instant settledAt,
        Instant createdAt,
        Long linkedTransactionId

) {
    public String getExactAmount() { return amount.setScale(2).toPlainString(); }
}
