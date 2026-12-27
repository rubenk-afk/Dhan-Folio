package com.pennypilot.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record UpiReviewRequest(
        @NotNull @Positive Long captureId,
        @NotNull UpiReviewAction action,
        @Positive Long accountId,
        @Positive Long categoryId,
        @Positive Long existingTransactionId,
        @Size(max = 255) String description,
        Boolean allowPotentialDuplicate,
        @DecimalMin("0.01") @Digits(integer = 17, fraction = 2) BigDecimal correctedAmount,
        UpiCaptureDirection correctedDirection,
        @Size(max = 120) String correctedCounterparty
) {
    public UpiReviewRequest(Long captureId, UpiReviewAction action, Long accountId, Long categoryId,
                            Long existingTransactionId, String description, Boolean allowPotentialDuplicate) {
        this(captureId, action, accountId, categoryId, existingTransactionId, description, allowPotentialDuplicate,
                null, null, null);
    }

    public UpiReviewRequest {
        // Missing/null JSON flags default safely to false with Jackson 3 record binding.
        allowPotentialDuplicate = Boolean.TRUE.equals(allowPotentialDuplicate);
    }
}
