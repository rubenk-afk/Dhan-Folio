package com.pennypilot.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record UpdateFinancialTransactionRequest(
        @NotNull Long expectedRevision,
        @NotNull @DecimalMin("0.01") @Digits(integer=17, fraction=2) BigDecimal amount,
        Long sourceAccountId,
        Long destinationAccountId,
        @NotBlank @Size(max=255) String description,
        java.time.Instant occurredAt,
        @Size(max=120) String merchant,
        @Size(max=500) String note,
        java.util.UUID clientOperationId
) {
    public UpdateFinancialTransactionRequest(Long expectedRevision, BigDecimal amount,
            Long sourceAccountId, Long destinationAccountId, String description,
            java.time.Instant occurredAt, String merchant, String note) {
        this(expectedRevision,amount,sourceAccountId,destinationAccountId,description,
                occurredAt,merchant,note,null);
    }
}
