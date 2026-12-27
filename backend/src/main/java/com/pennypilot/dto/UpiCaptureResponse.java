package com.pennypilot.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record UpiCaptureResponse(
        Long id,
        UUID clientEventId,
        UpiCaptureDirection direction,
        BigDecimal amount,
        String counterparty,
        String sourcePackage,
        String referenceId,
        Instant occurredAt,
        Instant receivedAt,
        UpiCaptureStatus status,
        Long possibleDuplicateOfCaptureId,
        Long linkedTransactionId,
        Instant reviewedAt
) { public String getExactAmount() { return amount.setScale(2).toPlainString(); } }
