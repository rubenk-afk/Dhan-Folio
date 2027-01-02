package com.pennypilot.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record TrashedTransactionResponse(Long id, String description, String type,
                                         BigDecimal amount, BigDecimal nativeAmount, String nativeCurrency,
                                         String exactAmount,String exactNativeAmount,
                                         Instant deletedAt, long revision,
                                         Long sourceAccountId, Long destinationAccountId,
                                         String paymentSource) {}
