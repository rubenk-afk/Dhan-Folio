package com.pennypilot.controller;

import com.pennypilot.dto.CreateGroupSettlementRequest;
import com.pennypilot.dto.GroupSettlementResponse;
import com.pennypilot.service.GroupSettlementService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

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
