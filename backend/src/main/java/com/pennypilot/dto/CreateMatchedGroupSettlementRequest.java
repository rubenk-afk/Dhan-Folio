package com.pennypilot.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record CreateMatchedGroupSettlementRequest(
        @NotNull @Valid CreateGroupSettlementRequest settlement,
        @NotNull @Valid MatchGroupSettlementRequest cashEntry
) {}
