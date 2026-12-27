package com.pennypilot.controller;

import com.pennypilot.dto.*;
import com.pennypilot.service.UpiReviewService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/upi/review")
public class UpiReviewController {
    private final UpiReviewService service;
    public UpiReviewController(UpiReviewService service) { this.service = service; }

    @PostMapping
    public UpiCaptureResponse review(@Valid @RequestBody UpiReviewRequest request,
                                     Authentication authentication) {
        return service.review((Long) authentication.getPrincipal(), request);
    }

    @PostMapping("/batch")
    public UpiBatchReviewResponse batch(@Valid @RequestBody UpiBatchReviewRequest request,
                                        Authentication authentication) {
        return service.reviewBatch((Long) authentication.getPrincipal(), request);
    }

    @GetMapping("/summary")
    public UpiReviewSummaryResponse summary(
            @RequestParam(defaultValue = "30") int remindAfterMinutes,
            Authentication authentication) {
        return service.summary((Long) authentication.getPrincipal(), remindAfterMinutes);
    }

    @GetMapping("/{captureId}/matches")
    public List<UpiMatchSuggestion> matches(@PathVariable Long captureId,
                                            Authentication authentication) {
        return service.suggestions((Long) authentication.getPrincipal(), captureId);
    }
}
