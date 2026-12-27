
package com.pennypilot.controller;

import com.pennypilot.dto.CreateSharedExpenseRequest;
import com.pennypilot.dto.SharedExpenseResponse;
import com.pennypilot.service.SharedExpenseService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/groups/{groupId}/expenses")
public class SharedExpenseController {

    private final SharedExpenseService expenseService;

    public SharedExpenseController(
            SharedExpenseService expenseService) {

        this.expenseService = expenseService;
    }

    @PostMapping
    public ResponseEntity<SharedExpenseResponse> createExpense(
            @PathVariable Long groupId,
            @Valid @RequestBody CreateSharedExpenseRequest request,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        SharedExpenseResponse response =
                expenseService.createExpense(
                        userId,
                        groupId,
                        request
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @GetMapping
    public List<SharedExpenseResponse> getExpenses(
            @PathVariable Long groupId,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        return expenseService.getExpenses(
                userId,
                groupId
        );
    }

    @GetMapping("/{expenseId}")
    public SharedExpenseResponse getExpense(
            @PathVariable Long groupId,
            @PathVariable Long expenseId,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        return expenseService.getExpense(
                userId,
                groupId,
                expenseId
        );
    }

    @DeleteMapping("/{expenseId}")
    public ResponseEntity<Void> voidExpense(
            @PathVariable Long groupId,
            @PathVariable Long expenseId,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        expenseService.voidExpense(
                userId,
                groupId,
                expenseId
        );

        return ResponseEntity.noContent().build();
    }
}
