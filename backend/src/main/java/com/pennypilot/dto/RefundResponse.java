package com.pennypilot.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record RefundResponse(Long id, BigDecimal amount, String reason, Instant createdAt) {}
