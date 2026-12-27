
package com.pennypilot.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record CreateGroupSettlementRequest(

        @NotNull
        UUID clientRequestId,

        @Positive
        Long fromFriendId,

        @Positive
        Long toFriendId,

        @NotNull
        @DecimalMin("0.01")
        @Digits(integer = 17, fraction = 2)
        BigDecimal amount,

        @Size(max = 255)
        String note,

        Instant settledAt

) {}
