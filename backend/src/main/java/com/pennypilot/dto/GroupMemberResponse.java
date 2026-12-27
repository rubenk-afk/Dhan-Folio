
package com.pennypilot.dto;

import java.time.Instant;

public record GroupMemberResponse(

        Long id,
        Long friendId,
        String friendName,
        String email,
        String phone,
        Instant joinedAt

) {}
