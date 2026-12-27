
package com.pennypilot.repository;

import com.pennypilot.entity.Transaction;
import com.pennypilot.entity.TransactionType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import com.pennypilot.dto.CategoryExpenseResponse;
import java.util.Optional;

public interface TransactionRepository
        extends JpaRepository<Transaction, Long> {
    java.util.Optional<Transaction> findByUser_IdAndClientRequestId(Long userId, String clientRequestId);

    List<Transaction> findTop20ByUser_IdOrderByOccurredAtDescIdDesc(Long userId);

    // 1. Get all transactions belonging to a user
    // Newest transactions appear first
    List<Transaction> findByUser_IdOrderByOccurredAtDescIdDesc(
            Long userId
    );

    // 2. Calculate total spending for a category
    // within a selected date range
    @Query("""
        SELECT SUM(t.amount)
        FROM Transaction t
        WHERE t.user.id = :userId
          AND t.category.id = :categoryId
          AND t.type = :type
          AND t.occurredAt >= :start
          AND t.occurredAt < :end
        """)
    BigDecimal sumMonthlySpending(
            @Param("userId") Long userId,
            @Param("categoryId") Long categoryId,
            @Param("type") TransactionType type,
            @Param("start") Instant start,
            @Param("end") Instant end
    );

    @Query("""
    SELECT SUM(t.amount)
    FROM Transaction t
    WHERE t.user.id = :userId
      AND t.type = :type
      AND t.occurredAt >= :start
      AND t.occurredAt < :end
    """)
    BigDecimal sumByUserAndTypeAndDateRange(
            @Param("userId") Long userId,
            @Param("type") TransactionType type,
            @Param("start") Instant start,
            @Param("end") Instant end
    );

    @Query("""
    SELECT new com.pennypilot.dto.CategoryExpenseResponse(
        c.id,
        COALESCE(c.name, 'Uncategorized'),
        SUM(t.amount)
    )
    FROM Transaction t
    LEFT JOIN t.category c
    WHERE t.user.id = :userId
      AND t.type = :type
      AND t.occurredAt >= :start
      AND t.occurredAt < :end
    GROUP BY c.id, c.name
    ORDER BY SUM(t.amount) DESC
    """)
    List<CategoryExpenseResponse> getCategoryExpenseBreakdown(
            @Param("userId") Long userId,
            @Param("type") TransactionType type,
            @Param("start") Instant start,
            @Param("end") Instant end
    );

    Optional<Transaction> findByIdAndUser_Id(
            Long transactionId,
            Long userId
    );


    List<Transaction> findByUser_IdAndTypeAndAmountAndOccurredAtBetween(
            Long userId, TransactionType type, BigDecimal amount,
            Instant start, Instant end);

    @Query("""
        SELECT new com.pennypilot.dto.SpendingTotal(COALESCE(t.merchant, 'Unknown merchant'), SUM(t.amount))
        FROM Transaction t
        WHERE t.user.id = :userId AND t.type = :type AND t.occurredAt >= :start AND t.occurredAt < :end
        GROUP BY t.merchant
        """)
    List<com.pennypilot.dto.SpendingTotal> merchantExpenses(Long userId, TransactionType type, Instant start, Instant end);

}
