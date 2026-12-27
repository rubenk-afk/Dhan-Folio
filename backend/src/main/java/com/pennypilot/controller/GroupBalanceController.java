
package com.pennypilot.controller;

import com.pennypilot.dto.GroupBalanceResponse;
import com.pennypilot.service.GroupBalanceService;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/groups/{groupId}/balances")
public class GroupBalanceController {

    private final GroupBalanceService balanceService;

    public GroupBalanceController(
            GroupBalanceService balanceService) {

        this.balanceService = balanceService;
    }

    @GetMapping
    public GroupBalanceResponse getGroupBalances(
            @PathVariable Long groupId,
            Authentication authentication) {

        Long userId =
                (Long) authentication.getPrincipal();

        return balanceService.getGroupBalances(
                userId,
                groupId
        );
    }
}
