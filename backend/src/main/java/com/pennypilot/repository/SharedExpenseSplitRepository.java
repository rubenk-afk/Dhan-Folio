
package com.pennypilot.repository;

import com.pennypilot.entity.SharedExpenseSplit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SharedExpenseSplitRepository
        extends JpaRepository<SharedExpenseSplit, Long> {

    // All splits belonging to an expense
    List<SharedExpenseSplit>
    findBySharedExpense_IdOrderByIdAsc(
            Long expenseId
    );

    // Prevent duplicate participants
    boolean existsBySharedExpense_IdAndParticipantKey(
            Long expenseId,
            String participantKey
    );
}
