package com.pennypilot.controller;

import com.pennypilot.dto.CreateGroupSettlementRequest;
import com.pennypilot.dto.CreateMatchedGroupSettlementRequest;
import com.pennypilot.dto.GroupSettlementResponse;
import com.pennypilot.dto.MatchGroupSettlementRequest;
import com.pennypilot.dto.AllocateGroupCashRequest;
import com.pennypilot.service.GroupSettlementService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/groups/{groupId}/settlements")
public class GroupSettlementController {

    private final GroupSettlementService settlementService;

    public GroupSettlementController(
            GroupSettlementService settlementService) {

        this.settlementService = settlementService;
    }

    // CREATE SETTLEMENT

    @PostMapping
    public ResponseEntity<GroupSettlementResponse> createSettlement(
            @PathVariable Long groupId,
            @Valid @RequestBody CreateGroupSettlementRequest request,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        GroupSettlementResponse response =
                settlementService.createSettlement(
                        userId,
                        groupId,
                        request
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    // GET ALL SETTLEMENTS

    @PostMapping("/from-cash-entry")
    public ResponseEntity<GroupSettlementResponse> createFromCashEntry(
            @PathVariable Long groupId,
            @Valid @RequestBody CreateMatchedGroupSettlementRequest request,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED).body(settlementService.createFromCashEntry(
                (Long)authentication.getPrincipal(),groupId,request));
    }

    // GET ALL SETTLEMENTS

    @GetMapping
    public List<GroupSettlementResponse> getSettlements(
            @PathVariable Long groupId,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        return settlementService.getSettlements(
                userId,
                groupId
        );
    }

    // GET SETTLEMENT DETAILS

    @GetMapping("/{settlementId}")
    public GroupSettlementResponse getSettlement(
            @PathVariable Long groupId,
            @PathVariable Long settlementId,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        return settlementService.getSettlement(
                userId,
                groupId,
                settlementId
        );
    }

    // VOID SETTLEMENT

    @PostMapping("/cash-allocation")
    public List<GroupSettlementResponse> allocateCash(@PathVariable Long groupId,
            @Valid @RequestBody AllocateGroupCashRequest request, Authentication authentication) {
        return settlementService.allocateCash((Long)authentication.getPrincipal(),groupId,request);
    }

    @GetMapping("/cash-allocation-totals")
    public Map<Long,String> cashAllocationTotals(@PathVariable Long groupId, Authentication authentication) {
        return settlementService.cashAllocationTotals((Long)authentication.getPrincipal(),groupId);
    }

    @PostMapping("/{settlementId}/cash-match")
    public GroupSettlementResponse matchCash(@PathVariable Long groupId, @PathVariable Long settlementId,
            @Valid @RequestBody MatchGroupSettlementRequest request, Authentication authentication) {
        return settlementService.matchCash((Long)authentication.getPrincipal(),groupId,settlementId,request);
    }

    @DeleteMapping("/{settlementId}/cash-match")
    public ResponseEntity<Void> unlinkCash(@PathVariable Long groupId, @PathVariable Long settlementId,
            Authentication authentication) {
        settlementService.unlinkCash((Long)authentication.getPrincipal(),groupId,settlementId);
        return ResponseEntity.noContent().build();
    }

    // VOID SETTLEMENT

    @DeleteMapping("/{settlementId}")
    public ResponseEntity<Void> voidSettlement(
            @PathVariable Long groupId,
            @PathVariable Long settlementId,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        settlementService.voidSettlement(
                userId,
                groupId,
                settlementId
        );

        return ResponseEntity.noContent().build();
    }
}
