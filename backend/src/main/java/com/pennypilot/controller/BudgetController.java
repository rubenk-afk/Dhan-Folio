
package com.pennypilot.controller;

import com.pennypilot.dto.CreateBudgetRequest;
import com.pennypilot.service.BudgetService;
import com.pennypilot.dto.UpdateBudgetRequest;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import com.pennypilot.dto.BudgetResponse;
import java.util.List;

import java.util.Map;

@RestController
@RequestMapping("/api/budgets")
public class BudgetController {

    private final BudgetService budgetService;

    public BudgetController(BudgetService budgetService) {
        this.budgetService = budgetService;
    }

    // CREATE MONTHLY BUDGET
    @PostMapping
    public ResponseEntity<Map<String, Long>> createBudget(
            @Valid @RequestBody CreateBudgetRequest request,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        Long budgetId = budgetService.createBudget(
                userId,
                request
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(Map.of("id", budgetId));
    }

    @GetMapping
    public ResponseEntity<List<BudgetResponse>> getMonthlyBudgets(
            @RequestParam int year,
            @RequestParam int month,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        List<BudgetResponse> budgets =
                budgetService.getMonthlyBudgets(
                        userId,
                        year,
                        month
                );

        return ResponseEntity.ok(budgets);
    }

    @PatchMapping("/{id}")
    public ResponseEntity<Void> updateBudget(
            @PathVariable Long id,
            @Valid @RequestBody UpdateBudgetRequest request,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        budgetService.updateBudget(
                userId,
                id,
                request
        );

        return ResponseEntity.noContent().build();
    }

}
