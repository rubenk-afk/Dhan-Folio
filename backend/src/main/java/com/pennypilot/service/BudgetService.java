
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
import org.springframework.jdbc.core.simple.JdbcClient;

@Service
public class BudgetService {

    private static final ZoneId ZONE =
            ZoneId.of("Asia/Kolkata");

    private final BudgetRepository budgetRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final TransactionRepository transactionRepository;
    private final RefundRepository refundRepository;
    private final JdbcClient jdbc;

    public BudgetService(
            BudgetRepository budgetRepository,
            CategoryRepository categoryRepository,
            UserRepository userRepository,
            TransactionRepository transactionRepository,
            RefundRepository refundRepository, JdbcClient jdbc) {

        this.budgetRepository = budgetRepository;
        this.categoryRepository = categoryRepository;
        this.userRepository = userRepository;
        this.transactionRepository = transactionRepository;
        this.refundRepository = refundRepository;
        this.jdbc = jdbc;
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
                limit.signum() <= 0 || limit.scale()>2 ||
                limit.precision()-limit.scale()>17) {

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
        budget.setRolloverMode(request.getRolloverMode()==null?
                com.pennypilot.entity.RolloverMode.NONE:request.getRolloverMode());
        budget.setPeriodStart(request.getPeriodStart());budget.setPeriodEnd(request.getPeriodEnd());
        budget.setPlannedAmount(planned(request.getPlannedAmount()));
        validatePeriod(userId,category.getId(),budget);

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

        return budgetRepository.findByUser_IdAndYearAndMonth(userId,year,month).stream()
                .map(target->calculate(userId,target)).toList();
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

        if (newLimit == null || newLimit.signum() <= 0 || newLimit.scale()>2 ||
                newLimit.precision()-newLimit.scale()>17) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Budget limit must be greater than zero"
            );
        }

        budget.setLimitAmount(newLimit);
        if(request.getRolloverMode()!=null)budget.setRolloverMode(request.getRolloverMode());
        if(Boolean.TRUE.equals(request.getCalendarPeriod())) {
            budget.setPeriodStart(null);budget.setPeriodEnd(null);
        } else if(request.getPeriodStart()!=null || request.getPeriodEnd()!=null) {
            budget.setPeriodStart(request.getPeriodStart());budget.setPeriodEnd(request.getPeriodEnd());
        }
        if(request.getPlannedAmount()!=null)budget.setPlannedAmount(planned(request.getPlannedAmount()));
        validatePeriod(userId,budget.getCategory().getId(),budget);
    }

    private record Window(java.time.LocalDate first,java.time.LocalDate last,Instant start,Instant end) {}
    private Window window(Budget b) {
        YearMonth anchor=YearMonth.of(b.getYear(),b.getMonth());
        var first=b.getPeriodStart()==null?anchor.atDay(1):b.getPeriodStart();
        var last=b.getPeriodEnd()==null?anchor.atEndOfMonth():b.getPeriodEnd();
        return new Window(first,last,first.atStartOfDay(ZONE).toInstant(),
                last.plusDays(1).atStartOfDay(ZONE).toInstant());
    }
    private BigDecimal planned(BigDecimal amount) {
        if(amount==null)return BigDecimal.ZERO;
        if(amount.signum()<0 || amount.scale()>2 || amount.precision()-amount.scale()>17)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid planned expense amount");
        return amount;
    }
    private void validatePeriod(Long userId,Long categoryId,Budget budget) {
        var first=budget.getPeriodStart();var last=budget.getPeriodEnd();
        if((first==null)!=(last==null))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Enter both custom period dates");
        if(first!=null) {
            if(!YearMonth.from(first).equals(YearMonth.of(budget.getYear(),budget.getMonth())) ||
                    last.isBefore(first) || last.isAfter(first.plusDays(365)) || last.getYear()>2100)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Custom period must start in the selected month and last at most 366 days");
        }
        Window selected=window(budget);
        for(Budget other:budgetRepository.findByUser_IdAndCategory_IdOrderByYearAscMonthAsc(userId,categoryId)) {
            if(other.getId().equals(budget.getId()))continue;
            Window existing=window(other);
            if(!selected.last().isBefore(existing.first()) && !existing.last().isBefore(selected.first()))
                throw new ResponseStatusException(HttpStatus.CONFLICT,"Budget periods for this category cannot overlap");
        }
    }
    private BudgetResponse calculate(Long userId,Budget target) {
        Long categoryId=target.getCategory().getId();
        boolean personalShare="PERSONAL_SHARE".equals(userRepository.findById(userId)
                .orElseThrow().getReimbursementMode());
        BigDecimal previousRemaining=BigDecimal.ZERO;
        YearMonth previousMonth=null;
        for(Budget budget:budgetRepository.findByUser_IdAndCategory_IdOrderByYearAscMonthAsc(userId,categoryId)) {
            YearMonth current=YearMonth.of(budget.getYear(),budget.getMonth());
            if(current.isAfter(YearMonth.of(target.getYear(),target.getMonth())))break;
            Window period=window(budget);
            BigDecimal gross=zeroIfNull(transactionRepository.sumMonthlySpending(userId,categoryId,
                    TransactionType.EXPENSE,period.start(),period.end()));
            // Budget cost belongs to the purchase period; the cash report still shows the receipt date.
            BigDecimal refunded=zeroIfNull(refundRepository.sumRefundsByOriginalPurchaseRange(
                    userId,categoryId,period.start(),period.end()));
            if(personalShare) {
                gross=gross.subtract(linkedFullCost(userId,categoryId,period))
                        .add(ownerShareCost(userId,categoryId,period));
                refunded=personalRefunds(userId,categoryId,period);
            }
            BigDecimal spent=gross.subtract(refunded);
            BigDecimal carry=BigDecimal.ZERO;
            if(previousMonth!=null && previousMonth.plusMonths(1).equals(current)) {
                carry=switch(budget.getRolloverMode()) {
                    case NONE -> BigDecimal.ZERO;
                    case POSITIVE_ONLY -> previousRemaining.max(BigDecimal.ZERO);
                    case FULL -> previousRemaining;
                };
            }
            BigDecimal effective=budget.getLimitAmount().add(carry);
            BigDecimal remaining=effective.subtract(spent);
            if(budget.getId().equals(target.getId())) {
                BigDecimal percentage=spent.movePointRight(2).divide(budget.getLimitAmount(),2,RoundingMode.HALF_UP);
                var today=java.time.LocalDate.now(ZONE);
                long total=java.time.temporal.ChronoUnit.DAYS.between(period.first(),period.last())+1;
                long elapsed=today.isBefore(period.first())?0:today.isAfter(period.last())?total:
                        java.time.temporal.ChronoUnit.DAYS.between(period.first(),today)+1;
                long remainingDays=total-elapsed;
                BigDecimal projected=elapsed==0?budget.getPlannedAmount():elapsed==total?spent:
                        spent.multiply(BigDecimal.valueOf(total)).divide(BigDecimal.valueOf(elapsed),2,RoundingMode.HALF_UP)
                                .add(budget.getPlannedAmount());
                BigDecimal daily=remainingDays==0?BigDecimal.ZERO:effective.subtract(spent)
                        .subtract(budget.getPlannedAmount()).divide(BigDecimal.valueOf(remainingDays),2,RoundingMode.HALF_UP);
                var response=new BudgetResponse(budget.getId(),categoryId,budget.getCategory().getName(),
                        budget.getYear(),budget.getMonth(),budget.getLimitAmount(),spent,remaining,
                        percentage,gross,refunded);
                response.setPlanning(budget.getRolloverMode().name(),period.first(),period.last(),
                        carry,effective,budget.getPlannedAmount(),projected,daily,
                        elapsed==total?"COMPLETE":projected.compareTo(effective)>0?"OVER_BUDGET":"ON_TRACK");
                response.setSpendingBasis(personalShare?"PERSONAL_SHARE":"CASH_BASED");
                return response;
            }
            previousMonth=current;previousRemaining=remaining;
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Budget not found");
    }

    private java.time.LocalDateTime utc(Instant instant) {
        return java.time.LocalDateTime.ofInstant(instant,java.time.ZoneOffset.UTC);
    }

    // Linked payments are already in the cash ledger. Replace each full payment with the
    // owner's split; unlinked friend-paid bills add the owner's cost without moving cash.
    private BigDecimal linkedFullCost(Long userId,Long categoryId,Window period) {
        return zeroIfNull(jdbc.sql("""
                SELECT SUM(e.amount) FROM shared_expenses e
                JOIN transactions t ON t.id=e.source_transaction_id AND t.user_id=e.owner_id
                WHERE e.owner_id=:user AND e.voided=0
                  AND t.category_id=:category AND t.type='EXPENSE'
                  AND t.occurred_at>=:start AND t.occurred_at<:end
                """).param("user",userId).param("category",categoryId)
                .param("start",utc(period.start())).param("end",utc(period.end()))
                .query(BigDecimal.class).optional().orElse(null));
    }

    private BigDecimal ownerShareCost(Long userId,Long categoryId,Window period) {
        return zeroIfNull(jdbc.sql("""
                SELECT SUM(s.amount) FROM shared_expenses e
                JOIN shared_expense_splits s ON s.shared_expense_id=e.id AND s.participant_key='OWNER'
                LEFT JOIN transactions t ON t.id=e.source_transaction_id AND t.user_id=e.owner_id
                WHERE e.owner_id=:user AND e.voided=0
                  AND ((e.source_transaction_id IS NULL AND e.category_id=:category)
                       OR (t.category_id=:category AND t.type='EXPENSE'))
                  AND COALESCE(t.occurred_at,e.spent_at)>=:start
                  AND COALESCE(t.occurred_at,e.spent_at)<:end
                """).param("user",userId).param("category",categoryId)
                .param("start",utc(period.start())).param("end",utc(period.end()))
                .query(BigDecimal.class).optional().orElse(null));
    }

    private BigDecimal personalRefunds(Long userId,Long categoryId,Window period) {
        var rows=jdbc.sql("""
                SELECT SUM(r.amount),e.amount,s.amount FROM refunds r
                JOIN transactions t ON t.id=r.original_transaction_id AND t.user_id=r.user_id
                LEFT JOIN shared_expenses e ON e.source_transaction_id=t.id AND e.owner_id=:user AND e.voided=0
                LEFT JOIN shared_expense_splits s ON s.shared_expense_id=e.id AND s.participant_key='OWNER'
                WHERE r.user_id=:user AND t.category_id=:category
                  AND t.occurred_at>=:start AND t.occurred_at<:end
                GROUP BY t.id,e.amount,s.amount
                """).param("user",userId).param("category",categoryId)
                .param("start",utc(period.start())).param("end",utc(period.end()))
                .query((row,n)->{
                    BigDecimal amount=row.getBigDecimal(1), full=row.getBigDecimal(2), share=row.getBigDecimal(3);
                    if(full==null) return amount;
                    if(share==null) return BigDecimal.ZERO;
                    return amount.multiply(share)
                            .divide(full,2,RoundingMode.HALF_UP).min(share);
                }).list();
        return rows.stream().reduce(BigDecimal.ZERO,BigDecimal::add);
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
