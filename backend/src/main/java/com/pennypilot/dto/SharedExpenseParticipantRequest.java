
package com.pennypilot.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record SharedExpenseParticipantRequest(

        @Positive
        Long friendId,

        @DecimalMin("0.01")
        @Digits(integer = 17, fraction = 2)
        BigDecimal amount,

        @DecimalMin("0.0001")
        @Digits(integer = 9, fraction = 4)
        BigDecimal portion

) {
    public SharedExpenseParticipantRequest(Long friendId, BigDecimal amount) {
        this(friendId, amount, null);
    }
}
