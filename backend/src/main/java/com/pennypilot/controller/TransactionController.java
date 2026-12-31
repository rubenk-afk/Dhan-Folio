
package com.pennypilot.controller;

import com.pennypilot.dto.CreateTransactionRequest;
import com.pennypilot.service.TransactionService;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import com.pennypilot.dto.TransactionResponse;
import java.util.List;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import com.pennypilot.dto.UpdateTransactionRequest;
import org.springframework.web.bind.annotation.PatchMapping;
import com.pennypilot.dto.UpdateTransactionCategoryRequest;
import org.springframework.web.bind.annotation.DeleteMapping;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final TransactionService transactionService;

    public TransactionController(
            TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @PostMapping
    public ResponseEntity<Map<String, Long>> createTransaction(
            @Valid @RequestBody CreateTransactionRequest request,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        Long transactionId = transactionService.createTransaction(
                userId,
                request
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(Map.of("id", transactionId));
    }

    @GetMapping
    public ResponseEntity<List<TransactionResponse>> getTransactions(
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        List<TransactionResponse> transactions =
                transactionService.getUserTransactions(userId);

        return ResponseEntity.ok(transactions);
    }

    @GetMapping("/{id}")
    public ResponseEntity<TransactionResponse> getTransactionById(
            @PathVariable Long id,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        TransactionResponse transaction =
                transactionService.getTransactionById(userId, id);

        return ResponseEntity.ok(transaction);
    }

    @PatchMapping("/{id}")
    public ResponseEntity<Void> updateTransaction(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTransactionRequest request,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        transactionService.updateTransaction(
                userId,
                id,
                request
        );

        return ResponseEntity.noContent().build();
    }

    @GetMapping("/trash")
    public List<com.pennypilot.dto.TrashedTransactionResponse> trash(Authentication authentication) {
        return transactionService.getTrash((Long) authentication.getPrincipal());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> trashTransaction(@PathVariable Long id,
            @Valid @RequestBody com.pennypilot.dto.TransactionMutationRequest request,
            Authentication authentication) {
        transactionService.trash((Long) authentication.getPrincipal(),id,request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/restore")
    public ResponseEntity<Void> restoreTransaction(@PathVariable Long id,
            @Valid @RequestBody com.pennypilot.dto.TransactionMutationRequest request,
            Authentication authentication) {
        transactionService.restore((Long) authentication.getPrincipal(),id,request);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/financial")
    public ResponseEntity<Void> updateFinancial(@PathVariable Long id,
            @Valid @RequestBody com.pennypilot.dto.UpdateFinancialTransactionRequest request,
            Authentication authentication) {
        transactionService.updateFinancial((Long) authentication.getPrincipal(), id, request);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/foreign-financial")
    public ResponseEntity<Void> updateForeignFinancial(@PathVariable Long id,
            @Valid @RequestBody com.pennypilot.dto.UpdateForeignFinancialTransactionRequest request,
            Authentication authentication) {
        transactionService.updateForeignFinancial((Long)authentication.getPrincipal(),id,request);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/category")
    public ResponseEntity<Void> updateTransactionCategory(
            @PathVariable Long id,
            @Valid @RequestBody UpdateTransactionCategoryRequest request,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        transactionService.updateTransactionCategory(
                userId,
                id,
                request
        );

        return ResponseEntity.noContent().build();
    }

    public record CategoryRemoval(@jakarta.validation.constraints.NotNull Long expectedRevision) {}
    @DeleteMapping("/{id}/category")
    public ResponseEntity<Void> removeTransactionCategory(
            @PathVariable Long id,
            @Valid @RequestBody CategoryRemoval request,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        transactionService.removeTransactionCategory(userId, id, request.expectedRevision());

        return ResponseEntity.noContent().build();
    }

}

