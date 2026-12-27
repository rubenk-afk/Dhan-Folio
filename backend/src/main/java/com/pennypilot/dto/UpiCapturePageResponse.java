package com.pennypilot.dto;

import java.util.List;

public record UpiCapturePageResponse(
        List<UpiCaptureResponse> items,
        int page,
        int size,
        long totalElements,
        boolean hasNext
) {}
