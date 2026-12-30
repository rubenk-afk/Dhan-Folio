package com.pennypilot.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.util.List;

/** A reviewed allocation of an existing cash movement; it never creates a transaction. */
public record AllocateGroupCashRequest(@NotNull @Positive Long transactionId,
                                       @NotNull @PositiveOrZero Long expectedRevision,
                                       @NotEmpty List<@NotNull @Positive Long> settlementIds) {}
