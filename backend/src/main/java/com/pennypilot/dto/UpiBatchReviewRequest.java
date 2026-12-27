package com.pennypilot.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record UpiBatchReviewRequest(
        @NotEmpty @Size(max = 100)
        List<@NotNull @Valid UpiReviewRequest> actions
) {}
