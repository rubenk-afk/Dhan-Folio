package com.pennypilot.dto;

import java.util.List;

public record UpiBatchReviewResponse(
        int processed,
        List<UpiCaptureResponse> captures
) {}
