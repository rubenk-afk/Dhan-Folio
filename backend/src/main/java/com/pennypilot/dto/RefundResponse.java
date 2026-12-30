package com.pennypilot.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record RefundResponse(Long id, BigDecimal amount, String exactAmount,
                             BigDecimal nativeAmount, String exactNativeAmount,
                             String reason, Instant createdAt) {}
