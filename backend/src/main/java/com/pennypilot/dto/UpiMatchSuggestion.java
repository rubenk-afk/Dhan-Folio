package com.pennypilot.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** Candidate matching transaction; not an automatic confirmation. */
public record UpiMatchSuggestion(
        Long transactionId,
        BigDecimal amount,
        String type,
        String description,
        Instant createdAt
) { public String getExactAmount() { return amount.setScale(2).toPlainString(); } }
