
package com.pennypilot.service;

import com.pennypilot.dto.BudgetResponse;
import com.pennypilot.dto.CreateBudgetRequest;
import com.pennypilot.dto.UpdateBudgetRequest;

import com.pennypilot.entity.Budget;
import com.pennypilot.entity.Category;
import com.pennypilot.entity.TransactionType;
import com.pennypilot.entity.User;

import com.pennypilot.repository.BudgetRepository;
import com.pennypilot.repository.CategoryRepository;
import com.pennypilot.repository.RefundRepository;
import com.pennypilot.repository.TransactionRepository;
import com.pennypilot.repository.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

@Service
public class BudgetService {

    private static final ZoneId ZONE =
            ZoneId.of("Asia/Kolkata");

    private final BudgetRepository budgetRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final TransactionRepository transactionRepository;
    private final RefundRepository refundRepository;

    public BudgetService(
            BudgetRepository budgetRepository,
            CategoryRepository categoryRepository,
            UserRepository userRepository,
            TransactionRepository transactionRepository,
            RefundRepository refundRepository) {

        this.budgetRepository = budgetRepository;
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
        this.transactionRepository = transactionRepository;
        this.refundRepository = refundRepository;
    }

    // ==========================================
    // 1. CREATE BUDGET
    // ==========================================

    @Transactional
    public Long createBudget(
            Long userId,
            CreateBudgetRequest request) {

        User user = userRepository.findById(userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.UNAUTHORIZED,
                                "User not found"
                        )
                );

        BigDecimal limit = request.getLimitAmount();

        if (request.getYear() < 2000 ||
                request.getYear() > 2100 ||
                request.getMonth() < 1 ||
                request.getMonth() > 12 ||
                limit == null ||
                limit.signum() <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid budget details"
            );
        }

        Category category = categoryRepository
                .findByIdAndUser_Id(
                        request.getCategoryId(),
                        userId
                )
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Category not found"
                        )
                );

        if (category.isArchived()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot budget an archived category"
            );
        }

        if (category.getType() != TransactionType.EXPENSE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Budgets require an EXPENSE category"
            );
        }

        boolean exists = budgetRepository
                .existsByUser_IdAndCategory_IdAndYearAndMonth(
                        userId,
                        category.getId(),
                        request.getYear(),
                        request.getMonth()
                );

        if (exists) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Budget already exists for this month"
            );
        }

        Budget budget = new Budget();

        budget.setUser(user);
        budget.setCategory(category);
        budget.setYear(request.getYear());
        budget.setMonth(request.getMonth());
        budget.setLimitAmount(limit);

        Budget savedBudget = budgetRepository.save(budget);

        return savedBudget.getId();
    }

    // ==========================================
    // 2. GET MONTHLY BUDGETS
    // REFUND-AWARE SPENDING
    // ==========================================

    @Transactional(readOnly = true)
    public List<BudgetResponse> getMonthlyBudgets(
            Long userId,
            int year,
            int month) {

        validateMonth(year, month);

        YearMonth selectedMonth = YearMonth.of(year, month);

        Instant start = selectedMonth
                .atDay(1)
                .atStartOfDay(ZONE)
                .toInstant();

        Instant end = selectedMonth
                .plusMonths(1)
                .atDay(1)
                .atStartOfDay(ZONE)
                .toInstant();

        List<Budget> budgets =
                budgetRepository.findByUser_IdAndYearAndMonth(
                        userId,
                        year,
                        month
                );

        return budgets.stream()
                .map(budget -> {

                    Long categoryId =
                            budget.getCategory().getId();

                    // 1. Gross spending in category
                    BigDecimal grossSpent =
                            transactionRepository.sumMonthlySpending(
                                    userId,
                                    categoryId,
                                    TransactionType.EXPENSE,
                                    start,
                                    end
                            );

                    grossSpent = zeroIfNull(grossSpent);

                    // 2. Refunds received in category
                    BigDecimal refunded =
                            refundRepository
                                    .sumRefundsByCategoryAndDateRange(
                                            userId,
                                            categoryId,
                                            start,
                                            end
                                    );

                    refunded = zeroIfNull(refunded);

                    // 3. Calculate net spending
                    BigDecimal netSpent =
                            grossSpent.subtract(refunded);

                    // 4. Get budget limit
                    BigDecimal limit =
                            budget.getLimitAmount();

                    // 5. Calculate remaining budget
                    BigDecimal remaining =
                            limit.subtract(netSpent);

                    // 6. Calculate percentage used
                    BigDecimal percentage =
                            netSpent
                                    .multiply(
                                            BigDecimal.valueOf(100)
                                    )
                                    .divide(
                                            limit,
                                            2,
                                            RoundingMode.HALF_UP
                                    );

                    // 7. Build response
                    return new BudgetResponse(
                            budget.getId(),
                            categoryId,
                            budget.getCategory().getName(),
                            budget.getYear(),
                            budget.getMonth(),
                            limit,
                            netSpent,
                            remaining,
                            percentage,
                            grossSpent,
                            refunded
                    );
                })
                .toList();
    }

    // ==========================================
    // 3. UPDATE BUDGET
    // ==========================================

    @Transactional
    public void updateBudget(
            Long userId,
            Long budgetId,
            UpdateBudgetRequest request) {

        Budget budget = budgetRepository
                .findByIdAndUser_Id(budgetId, userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Budget not found"
                        )
                );

        BigDecimal newLimit = request.getLimitAmount();

        if (newLimit == null || newLimit.signum() <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Budget limit must be greater than zero"
            );
        }

        budget.setLimitAmount(newLimit);
    }

    // ==========================================
    // 4. HELPER METHODS
    // ==========================================

    private void validateMonth(int year, int month) {

        if (year < 2000 || year > 2100 ||
                month < 1 || month > 12) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid year or month"
            );
        }
    }

    private BigDecimal zeroIfNull(BigDecimal value) {
        return value == null
                ? BigDecimal.ZERO
                : value;
    }
}
