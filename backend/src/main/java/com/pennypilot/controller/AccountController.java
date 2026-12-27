
package com.pennypilot.controller;

import com.pennypilot.dto.AccountResponse;
import com.pennypilot.dto.CreateAccountRequest;
import com.pennypilot.service.AccountService;
import com.pennypilot.service.AccountReconciliationService;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

import com.pennypilot.dto.UpdateAccountRequest;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService accountService;

    private final AccountReconciliationService reconciliations;

    public AccountController(AccountService accountService, AccountReconciliationService reconciliations) {
        this.accountService = accountService;
        this.reconciliations = reconciliations;
    }

    // 1. CREATE ACCOUNT
    @PostMapping
    public ResponseEntity<Map<String, Long>> createAccount(
            @Valid @RequestBody CreateAccountRequest request,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        Long accountId = accountService.createAccount(
                userId,
                request
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(Map.of("id", accountId));
    }

    // 2. GET ALL ACTIVE ACCOUNTS
    @GetMapping
    public ResponseEntity<List<AccountResponse>> getAccounts(
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        List<AccountResponse> accounts =
                accountService.getUserAccounts(userId);

        return ResponseEntity.ok(accounts);
    }

    @GetMapping("/archived")
    public ResponseEntity<List<AccountResponse>> getArchivedAccounts(Authentication authentication) {
        return ResponseEntity.ok(accountService.getArchivedAccounts((Long) authentication.getPrincipal()));
    }

    // 3. ARCHIVE ACCOUNT (SOFT DELETE)
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> archiveAccount(
            @PathVariable Long id,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        accountService.archiveAccount(userId, id);

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/restore")
    public ResponseEntity<Void> restoreAccount(
            @PathVariable Long id,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        accountService.restoreAccount(userId, id);

        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}")
    public ResponseEntity<Void> updateAccount(
            @PathVariable Long id,
            @Valid @RequestBody UpdateAccountRequest request,
            Authentication authentication) {

        Long userId = (Long) authentication.getPrincipal();

        accountService.updateAccount(
                userId,
                id,
                request
        );

        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/reconciliations")
    public List<AccountReconciliationService.Entry> history(@PathVariable Long id, Authentication auth) {
        return reconciliations.history((Long) auth.getPrincipal(), id);
    }

    @PostMapping("/{id}/reconciliations")
    public AccountReconciliationService.Entry reconcile(@PathVariable Long id, Authentication auth,
                                                       @Valid @RequestBody AccountReconciliationService.Request request) {
        return reconciliations.reconcile((Long) auth.getPrincipal(), id, request);
    }

}
