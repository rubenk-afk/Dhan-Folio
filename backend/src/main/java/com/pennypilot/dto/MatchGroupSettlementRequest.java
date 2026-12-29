package com.pennypilot.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

public record MatchGroupSettlementRequest(@NotNull @Positive Long transactionId,
                                          @NotNull @PositiveOrZero Long expectedRevision) {}
