
package com.pennypilot.repository;

import com.pennypilot.entity.SharedExpense;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SharedExpenseRepository
        extends JpaRepository<SharedExpense, Long> {

    // All active shared expenses in a group
    List<SharedExpense>
    findByExpenseGroup_IdAndOwner_IdAndVoidedFalseOrderBySpentAtDesc(
            Long groupId,
            Long userId
    );

    // Retrieve only an expense owned by the user
    Optional<SharedExpense>
    findByIdAndOwner_IdAndVoidedFalse(
            Long expenseId,
            Long userId
    );

    // Prevent reusing the same personal transaction
    boolean existsBySourceTransaction_Id(
            Long transactionId
    );
    @org.springframework.data.jpa.repository.Query("""
        SELECT new com.pennypilot.dto.SpendingTotal(g.name, SUM(e.amount))
        FROM SharedExpense e JOIN e.expenseGroup g
        WHERE e.owner.id = :userId AND e.voided = false AND e.spentAt >= :start AND e.spentAt < :end
        GROUP BY g.id, g.name ORDER BY SUM(e.amount) DESC, g.name
        """)
    List<com.pennypilot.dto.SpendingTotal> groupSpending(Long userId, java.time.Instant start, java.time.Instant end);
}
