package com.pennypilot.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record CreateUpiCaptureRequest(

        @NotNull
        UUID clientEventId,

        @NotNull
        UpiCaptureDirection direction,

        @NotNull
        @DecimalMin("0.01")
        @Digits(integer = 17, fraction = 2)
        BigDecimal amount,

        @Size(max = 120)
        String counterparty,

        @NotBlank
        @Size(max = 180)
        @Pattern(regexp = "[A-Za-z0-9_.]+")
        String sourcePackage,

        @Size(max = 80)
        String referenceId,

        @NotNull
        Instant occurredAt
) {}
