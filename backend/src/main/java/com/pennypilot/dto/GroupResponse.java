
package com.pennypilot.dto;

import java.time.Instant;

public record GroupResponse(

        Long id,
        String name,
        String description,
        Instant createdAt,
        Instant updatedAt

) {}
