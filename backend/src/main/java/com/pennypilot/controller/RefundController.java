
package com.pennypilot.controller;

import com.pennypilot.dto.CreateRefundRequest;
import com.pennypilot.dto.RefundResponse;
import com.pennypilot.service.RefundService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/transactions")
public class RefundController {

    private final RefundService refundService;

    public RefundController(RefundService refundService) {
        this.refundService = refundService;
    }

    @GetMapping("/{transactionId}/refunds")
    public List<RefundResponse> getRefunds(@PathVariable Long transactionId, Authentication authentication) {
        return refundService.getRefunds((Long) authentication.getPrincipal(), transactionId);
    }

    // CREATE A REFUND
    @PostMapping("/{transactionId}/refunds")
    public ResponseEntity<Map<String, Long>> createRefund(
            @PathVariable Long transactionId,
            @Valid @RequestBody CreateRefundRequest request,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        Long refundId = refundService.createRefund(
                userId,
                transactionId,
                request
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(Map.of("id", refundId));
    }
}
