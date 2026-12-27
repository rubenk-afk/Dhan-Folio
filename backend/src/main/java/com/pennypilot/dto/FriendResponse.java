
package com.pennypilot.dto;

import java.time.Instant;

public record FriendResponse(
        Long id,
        String name,
        String email,
        String phone,
        Instant createdAt,
        Instant updatedAt
) {}
