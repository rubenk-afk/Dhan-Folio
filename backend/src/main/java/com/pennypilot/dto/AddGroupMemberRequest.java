
package com.pennypilot.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record AddGroupMemberRequest(

        @NotNull(message = "Friend ID is required")
        @Positive(message = "Friend ID must be positive")
        Long friendId

) {}
