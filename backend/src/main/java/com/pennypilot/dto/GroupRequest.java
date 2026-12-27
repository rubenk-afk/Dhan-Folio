
package com.pennypilot.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record GroupRequest(

        @NotBlank(message = "Group name is required")
        @Size(max = 120)
        String name,

        @Size(max = 500)
        String description

) {}
