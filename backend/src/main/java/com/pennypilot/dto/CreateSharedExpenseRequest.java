
package com.pennypilot.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record CreateSharedExpenseRequest(

        @NotBlank
        @Size(max = 120)
        String title,

        @Size(max = 500)
        String description,

        @NotNull
        @DecimalMin("0.01")
        @Digits(integer = 17, fraction = 2)
        BigDecimal amount,

        @Positive
        Long paidByFriendId,

        @Positive
        Long sourceTransactionId,

        Instant spentAt,

        @NotNull
        SharedSplitMode splitMode,

        @NotEmpty
        @Size(max = 100)
        List<@NotNull @Valid SharedExpenseParticipantRequest> participants,

        @Positive
        Long categoryId

) {
    public CreateSharedExpenseRequest(String title, String description, BigDecimal amount, Long paidByFriendId,
                                      Long sourceTransactionId, Instant spentAt, SharedSplitMode splitMode,
                                      List<SharedExpenseParticipantRequest> participants) {
        this(title, description, amount, paidByFriendId, sourceTransactionId, spentAt, splitMode, participants, null);
    }
}
