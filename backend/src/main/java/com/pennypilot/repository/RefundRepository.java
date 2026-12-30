
package com.pennypilot.repository;

import com.pennypilot.entity.Refund;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import com.pennypilot.dto.CategoryExpenseResponse;

import java.math.BigDecimal;
import java.util.List;

public interface RefundRepository
        extends JpaRepository<Refund, Long> {
    java.util.Optional<Refund> findByUser_IdAndClientRequestId(Long userId, String clientRequestId);

    List<Refund> findByUser_IdOrderByCreatedAtDesc(
            Long userId
    );

    List<Refund> findByUser_IdAndOriginalTransaction_IdOrderByCreatedAtDescIdDesc(Long userId, Long originalTransactionId);

    @Query("""
        SELECT SUM(r.amount)
        FROM Refund r
        WHERE r.originalTransaction.id = :transactionId
          AND r.user.id = :userId
        """)
    BigDecimal getTotalRefunded(
            @Param("transactionId") Long transactionId,
            @Param("userId") Long userId
    );

    @Query("SELECT SUM(r.nativeAmount) FROM Refund r WHERE r.originalTransaction.id=:transactionId AND r.user.id=:userId")
    BigDecimal getTotalNativeRefunded(Long transactionId, Long userId);

    @Query("""
    SELECT SUM(r.amount)
    FROM Refund r
    WHERE r.user.id = :userId
      AND r.createdAt >= :start
      AND r.createdAt < :end
    """)
    BigDecimal sumRefundsByUserAndDateRange(
            @Param("userId") Long userId,
            @Param("start") Instant start,
            @Param("end") Instant end
    );


    @Query("""
    SELECT SUM(r.amount)
    FROM Refund r
    WHERE r.user.id = :userId
      AND r.originalTransaction.category.id = :categoryId
      AND r.createdAt >= :start
      AND r.createdAt < :end
    """)
    BigDecimal sumRefundsByCategoryAndDateRange(
            @Param("userId") Long userId,
            @Param("categoryId") Long categoryId,
            @Param("start") Instant start,
            @Param("end") Instant end
    );

    @Query("""
        SELECT SUM(r.amount) FROM Refund r
        WHERE r.user.id=:userId AND r.originalTransaction.category.id=:categoryId
          AND r.originalTransaction.occurredAt >= :start
          AND r.originalTransaction.occurredAt < :end
        """)
    BigDecimal sumRefundsByOriginalPurchaseRange(Long userId,Long categoryId,Instant start,Instant end);

    @Query("""
    SELECT new com.pennypilot.dto.CategoryExpenseResponse(
        c.id,
        COALESCE(c.name, 'Uncategorized'),
        SUM(r.amount)
    )
    FROM Refund r
    JOIN r.originalTransaction t
    LEFT JOIN t.category c
    WHERE r.user.id = :userId
      AND r.createdAt >= :start
      AND r.createdAt < :end
    GROUP BY c.id, c.name
    """)
    List<CategoryExpenseResponse> getRefundBreakdownByCategory(
            @Param("userId") Long userId,
            @Param("start") Instant start,
            @Param("end") Instant end
    );

    @Query("""
        SELECT new com.pennypilot.dto.SpendingTotal(COALESCE(t.merchant, 'Unknown merchant'), SUM(r.amount))
        FROM Refund r JOIN r.originalTransaction t
        WHERE r.user.id = :userId AND r.createdAt >= :start AND r.createdAt < :end
        GROUP BY t.merchant
        """)
    List<com.pennypilot.dto.SpendingTotal> merchantRefunds(Long userId, Instant start, Instant end);

}
