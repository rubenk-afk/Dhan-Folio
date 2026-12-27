package com.pennypilot.dto;

import java.time.Instant;

/** Client-pollable reminder summary; the server sends no push notifications. */
public record UpiReviewSummaryResponse(
        long pendingCount,
        long possibleDuplicateCount,
        long remindersDue,
        Instant oldestPendingReceivedAt,
        Instant calculatedAt
) {}
