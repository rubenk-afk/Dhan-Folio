package com.pennypilot.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record TransactionMutationRequest(@NotNull Long expectedRevision,
                                         @NotNull UUID clientOperationId) {}
