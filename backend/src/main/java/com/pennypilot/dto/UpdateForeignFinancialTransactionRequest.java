package com.pennypilot.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Reviewed native and ledger correction, also used by the durable offline sync queue. */
public record UpdateForeignFinancialTransactionRequest(
        @NotNull Long expectedRevision,
        @NotNull Long accountId,
        @NotNull @DecimalMin("0.01") @Digits(integer=17,fraction=2) BigDecimal nativeAmount,
        @NotNull @DecimalMin("0.01") @Digits(integer=17,fraction=2) BigDecimal amount,
        @NotNull @DecimalMin("0.000000000001") @Digits(integer=12,fraction=12) BigDecimal ledgerPerNative,
        @NotNull LocalDate conversionDate,
        @NotNull UUID clientOperationId
) {}
