
package com.pennypilot.repository;

import com.pennypilot.entity.GroupSettlement;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GroupSettlementRepository
        extends JpaRepository<GroupSettlement, Long> {

    List<GroupSettlement>
    findByExpenseGroup_IdAndOwner_IdAndVoidedFalseOrderBySettledAtDesc(
            Long groupId,
            Long userId
    );

    Optional<GroupSettlement>
    findByIdAndExpenseGroup_IdAndOwner_IdAndVoidedFalse(
            Long settlementId,
            Long groupId,
            Long userId
    );

    // Lookup includes voided records to prevent
    // accidentally reusing a previous request ID.
    Optional<GroupSettlement>
    findByExpenseGroup_IdAndOwner_IdAndClientRequestId(
            Long groupId,
            Long userId,
            String clientRequestId
    );

    boolean existsByExpenseGroup_IdAndOwner_IdAndVoidedFalse(
            Long groupId,
            Long userId
    );

}
