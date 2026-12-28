
package com.pennypilot.repository;

import com.pennypilot.entity.Budget;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BudgetRepository
        extends JpaRepository<Budget, Long> {

    // Get all budgets for a user in a specific month
    List<Budget> findByUser_IdAndYearAndMonth(
            Long userId,
            int year,
            int month
    );

    // Find a specific budget owned by a user
    Optional<Budget> findByIdAndUser_Id(
            Long budgetId,
            Long userId
    );

    // Prevent duplicate monthly category budgets
    boolean existsByUser_IdAndCategory_IdAndYearAndMonth(
            Long userId,
            Long categoryId,
            int year,
            int month
    );
    List<Budget> findByUser_IdAndCategory_IdOrderByYearAscMonthAsc(Long userId,Long categoryId);
}
