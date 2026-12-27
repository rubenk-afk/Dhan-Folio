package com.pennypilot.controller;

import com.pennypilot.dto.CreateUpiCaptureRequest;
import com.pennypilot.dto.UpiCapturePageResponse;
import com.pennypilot.dto.UpiCaptureResponse;
import com.pennypilot.dto.UpiCaptureStatus;
import com.pennypilot.service.UpiCaptureService;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/upi/captures")
public class UpiCaptureController {

    private final UpiCaptureService captureService;

    public UpiCaptureController(UpiCaptureService captureService) {
        this.captureService = captureService;
    }

    @PostMapping
    public ResponseEntity<UpiCaptureResponse> createCapture(
            @Valid @RequestBody CreateUpiCaptureRequest request,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();
        UpiCaptureService.CaptureResult result =
                captureService.createCapture(userId, request);

        return ResponseEntity
                .status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(result.response());
    }

    @GetMapping
    public UpiCapturePageResponse listCaptures(
            @RequestParam(required = false) UpiCaptureStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();
        return captureService.listCaptures(userId, status, page, size);
    }

    @GetMapping("/{captureId}")
    public UpiCaptureResponse getCapture(
            @PathVariable Long captureId,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();
        return captureService.getCapture(userId, captureId);
    }
}
