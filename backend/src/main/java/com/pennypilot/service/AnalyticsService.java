
package com.pennypilot.service;

import com.pennypilot.dto.MonthlySummaryResponse;
import com.pennypilot.dto.CategoryExpenseResponse;
import com.pennypilot.dto.MonthlyTrendResponse;
import com.pennypilot.dto.SpendingTotal;
import com.pennypilot.repository.SharedExpenseRepository;

import com.pennypilot.entity.TransactionType;

import com.pennypilot.repository.TransactionRepository;
import com.pennypilot.repository.RefundRepository;
import org.springframework.jdbc.core.simple.JdbcClient;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Comparator;

@Service
public class AnalyticsService {

    private final TransactionRepository transactionRepository;
    private final RefundRepository refundRepository;
    private final SharedExpenseRepository sharedExpenses;
    private final JdbcClient jdbc;

    private static final ZoneId ZONE =
            ZoneId.of("Asia/Kolkata");

    public AnalyticsService(
            TransactionRepository transactionRepository,
            RefundRepository refundRepository, SharedExpenseRepository sharedExpenses, JdbcClient jdbc) {

        this.transactionRepository = transactionRepository;
        this.refundRepository = refundRepository;
        this.sharedExpenses = sharedExpenses;
        this.jdbc = jdbc;
    }

    // ==========================================
    // 1. MONTHLY FINANCIAL SUMMARY
    // ==========================================

    @Transactional(readOnly = true)
    public MonthlySummaryResponse getMonthlySummary(
            Long userId,
            int year,
            int month) {

        validateMonth(year, month);

        YearMonth selectedMonth = YearMonth.of(year, month);

        Instant start = getMonthStart(selectedMonth);
        Instant end = getMonthStart(selectedMonth.plusMonths(1));
        return summarize(userId, year, month, start, end);
    }

    private MonthlySummaryResponse summarize(Long userId, int year, int month, Instant start, Instant end) {
        // Calculate income
        BigDecimal income =
                transactionRepository.sumByUserAndTypeAndDateRange(
                        userId,
                        TransactionType.INCOME,
                        start,
                        end
                );

        // Calculate gross expenses
        BigDecimal expenses =
                transactionRepository.sumByUserAndTypeAndDateRange(
                        userId,
                        TransactionType.EXPENSE,
                        start,
                        end
                );

        // Calculate refunds received this month
        BigDecimal refunds =
                refundRepository.sumRefundsByUserAndDateRange(
                        userId,
                        start,
                        end
                );

        // Handle null results
        var interest=loanInterest(userId,start,end);
        income = zeroIfNull(income).add(interest.received());
        expenses = zeroIfNull(expenses).add(interest.paid());
        refunds = zeroIfNull(refunds);

        // Calculate net expenses
        BigDecimal netExpenses =
                expenses.subtract(refunds);

        // Net cash flow after expenses and refunds
        BigDecimal netSavings =
                income.subtract(netExpenses);

        return new MonthlySummaryResponse(
                year,
                month,
                income,
                expenses,
                refunds,
                netExpenses,
                netSavings
        );
    }

    // ==========================================
    // 2. CATEGORY-WISE EXPENSE ANALYTICS
    // ==========================================


    @Transactional(readOnly = true)
    public List<CategoryExpenseResponse> getCategoryExpenses(
            Long userId,
            int year,
            int month) {

        validateMonth(year, month);

        YearMonth selectedMonth = YearMonth.of(year, month);

        Instant start = getMonthStart(selectedMonth);
        Instant end = getMonthStart(selectedMonth.plusMonths(1));
        return categories(userId, start, end);
    }

    private List<CategoryExpenseResponse> categories(Long userId, Instant start, Instant end) {
        // STEP 1: Get gross expenses by category
        List<CategoryExpenseResponse> expenses =
                transactionRepository.getCategoryExpenseBreakdown(
                        userId,
                        TransactionType.EXPENSE,
                        start,
                        end
                );

        // STEP 2: Get refunds received in this month
        List<CategoryExpenseResponse> refunds =
                refundRepository.getRefundBreakdownByCategory(
                        userId,
                        start,
                        end
                );

        // STEP 3: Group by category ID
        Map<Long, CategoryExpenseResponse> netSpending =
                new HashMap<>();

        for (CategoryExpenseResponse expense : expenses) {
            netSpending.put(
                    expense.getCategoryId(),
                    expense
            );
        }

        // STEP 4: Subtract refunds from category spending
        for (CategoryExpenseResponse refund : refunds) {

            CategoryExpenseResponse adjustment =
                    new CategoryExpenseResponse(
                            refund.getCategoryId(),
                            refund.getCategoryName(),
                            refund.getTotalSpent().negate()
                    );

            netSpending.merge(
                    refund.getCategoryId(),
                    adjustment,
                    (existing, incoming) ->
                            new CategoryExpenseResponse(
                                    existing.getCategoryId(),
                                    existing.getCategoryName(),
                                    existing.getTotalSpent().add(
                                            incoming.getTotalSpent()
                                    )
                            )
            );
        }

        // STEP 5: Return highest net spending first
        return netSpending.values()
                .stream()
                .sorted(
                        Comparator.comparing(
                                CategoryExpenseResponse::getTotalSpent
                        ).reversed()
                )
                .toList();
    }


    public record Line(String name, String amount) {}
    public record Trend(int year, int month, String income, String netSpending) {}
    public record MonthlyReport(int year, int month, String income, String grossSpending, String refunds,
                                String netSpending, String savings, String savingsRate, List<Line> categories,
                                List<Line> merchants, List<Trend> trend, PersonalCost personalCost,
                                ReimbursementCash reimbursements, LoanInterest loanInterest) {}
    public record ReimbursementCash(String received,String paid,List<Line> receivedByCategory,
                                    List<Line> paidByCategory,String unallocatedReceived,String unallocatedPaid) {}
    public record LoanInterest(String received,String paid) {}
    public record PersonalCost(String gross, String purchasePeriodRefunds, String net,
                               String sharedOwnerShares, String linkedPaymentsReplaced) {}

    private record SharedCost(BigDecimal fullAmount, BigDecimal ownerShare, boolean linked) {}

    // The personal view attributes refunds to the original purchase month. Settlements do not
    // create a second expense; they only clear amounts owed between people.
    private PersonalCost personalCost(long userId, Instant start, Instant end, BigDecimal ledgerGross,
                                      BigDecimal matchedRepaymentsPaid) {
        var shared = jdbc.sql("""
                SELECT e.amount, COALESCE(s.amount, 0), e.source_transaction_id
                FROM shared_expenses e
                LEFT JOIN shared_expense_splits s ON s.shared_expense_id=e.id AND s.participant_key='OWNER'
                LEFT JOIN transactions t ON t.id=e.source_transaction_id
                WHERE e.owner_id=:user AND e.voided=0
                  AND COALESCE(t.occurred_at,e.spent_at)>=:start
                  AND COALESCE(t.occurred_at,e.spent_at)<:end
                """).param("user", userId).param("start", java.time.LocalDateTime.ofInstant(start, java.time.ZoneOffset.UTC))
                .param("end", java.time.LocalDateTime.ofInstant(end, java.time.ZoneOffset.UTC))
                .query((row, n) -> new SharedCost(row.getBigDecimal(1), row.getBigDecimal(2), row.getObject(3)!=null)).list();
        BigDecimal shares=BigDecimal.ZERO, linked=BigDecimal.ZERO;
        for (var cost:shared) {
            shares=shares.add(cost.ownerShare());
            if (cost.linked()) linked=linked.add(cost.fullAmount());
        }
        BigDecimal gross=ledgerGross.subtract(linked).subtract(matchedRepaymentsPaid).add(shares);
        var refunds = jdbc.sql("""
                SELECT SUM(r.amount), t.amount, e.amount, s.amount
                FROM refunds r JOIN transactions t ON t.id=r.original_transaction_id
                LEFT JOIN shared_expenses e ON e.source_transaction_id=t.id AND e.voided=0 AND e.owner_id=:user
                LEFT JOIN shared_expense_splits s ON s.shared_expense_id=e.id AND s.participant_key='OWNER'
                WHERE r.user_id=:user AND t.user_id=:user AND t.occurred_at>=:start AND t.occurred_at<:end
                GROUP BY t.id,t.amount,e.amount,s.amount
                """).param("user", userId).param("start", java.time.LocalDateTime.ofInstant(start, java.time.ZoneOffset.UTC))
                .param("end", java.time.LocalDateTime.ofInstant(end, java.time.ZoneOffset.UTC))
                .query((row, n) -> {
                    BigDecimal amount=row.getBigDecimal(1), share=row.getBigDecimal(4);
                    if (row.getBigDecimal(3)==null) return amount;
                    if (share==null) return BigDecimal.ZERO;
                    return amount.multiply(share).divide(row.getBigDecimal(3),2,java.math.RoundingMode.HALF_UP)
                            .min(share);
                }).list();
        BigDecimal attributed=refunds.stream().reduce(BigDecimal.ZERO,BigDecimal::add);
        return new PersonalCost(money(gross),money(attributed),money(gross.subtract(attributed)),
                money(shares),money(linked));
    }

    private static String money(BigDecimal value) {
        return value.setScale(2).toPlainString();
    }

    private record CashTotals(BigDecimal received,BigDecimal paid) {}
    private record CashCategory(long id,String name) {}
    private record SettlementCash(BigDecimal amount,boolean received,Long categoryId,String categoryName) {}
    private CashTotals loanInterest(long userId,Instant start,Instant end) {
        return jdbc.sql("""
                SELECT COALESCE(SUM(CASE WHEN l.direction='LENT' THEN
                           CASE WHEN e.kind='INTEREST' THEN e.amount
                                WHEN e.kind='REVERSAL' AND original.kind='INTEREST' THEN -e.amount ELSE 0 END ELSE 0 END),0),
                       COALESCE(SUM(CASE WHEN l.direction='BORROWED' THEN
                           CASE WHEN e.kind='INTEREST' THEN e.amount
                                WHEN e.kind='REVERSAL' AND original.kind='INTEREST' THEN -e.amount ELSE 0 END ELSE 0 END),0)
                FROM loan_events e JOIN loans l ON l.id=e.loan_id AND l.user_id=e.user_id
                LEFT JOIN loan_events original ON original.id=e.reverses_event_id AND original.loan_id=e.loan_id
                WHERE e.user_id=:user AND e.kind IN ('INTEREST','REVERSAL')
                  AND e.created_at>=:start AND e.created_at<:end
                """).param("user",userId)
                .param("start",java.time.LocalDateTime.ofInstant(start,java.time.ZoneOffset.UTC))
                .param("end",java.time.LocalDateTime.ofInstant(end,java.time.ZoneOffset.UTC))
                .query((row,n)->new CashTotals(row.getBigDecimal(1),row.getBigDecimal(2))).single();
    }
    private ReimbursementCash reimbursementCash(long userId,Instant start,Instant end) {
        // The settlement amount belongs to the cash-entry month. Group bills supply a category
        // only when all active bills have the same explicit category; no proportional guessing.
        var rows=jdbc.sql("""
                SELECT s.amount,s.to_friend_id IS NULL,g.category_id,c.name
                FROM group_settlements s JOIN transactions t ON t.id=s.linked_transaction_id
                LEFT JOIN (
                    SELECT e.group_id,MIN(COALESCE(source.category_id,e.category_id)) category_id,
                           COUNT(*) bills,COUNT(COALESCE(source.category_id,e.category_id)) categorized,
                           COUNT(DISTINCT COALESCE(source.category_id,e.category_id)) category_count,
                           SUM(CASE WHEN source.category_id IS NOT NULL AND e.category_id IS NOT NULL
                                         AND source.category_id<>e.category_id THEN 1 ELSE 0 END) conflicting
                    FROM shared_expenses e
                    LEFT JOIN transactions source ON source.id=e.source_transaction_id AND source.user_id=e.owner_id
                    WHERE e.owner_id=:user AND e.voided=0 GROUP BY e.group_id
                ) g ON g.group_id=s.group_id AND g.bills=g.categorized
                     AND g.category_count=1 AND g.conflicting=0
                LEFT JOIN categories c ON c.id=g.category_id AND c.user_id=:user AND c.type='EXPENSE'
                WHERE s.owner_id=:user AND t.user_id=:user AND s.voided=0
                  AND t.deleted_at IS NULL AND t.occurred_at>=:start AND t.occurred_at<:end
                """).param("user",userId)
                .param("start",java.time.LocalDateTime.ofInstant(start,java.time.ZoneOffset.UTC))
                .param("end",java.time.LocalDateTime.ofInstant(end,java.time.ZoneOffset.UTC))
                .query((row,n)->new SettlementCash(row.getBigDecimal(1),row.getBoolean(2),
                        row.getObject(3)==null?null:row.getLong(3),row.getString(4))).list();
        BigDecimal received=BigDecimal.ZERO,paid=BigDecimal.ZERO,unallocatedReceived=BigDecimal.ZERO,
                unallocatedPaid=BigDecimal.ZERO;
        Map<CashCategory,BigDecimal> receivedCategories=new HashMap<>(),paidCategories=new HashMap<>();
        for(var row:rows){
            if(row.received()) received=received.add(row.amount()); else paid=paid.add(row.amount());
            if(row.categoryId()==null || row.categoryName()==null) {
                if(row.received())unallocatedReceived=unallocatedReceived.add(row.amount());
                else unallocatedPaid=unallocatedPaid.add(row.amount());
            } else {
                var target=row.received()?receivedCategories:paidCategories;
                target.merge(new CashCategory(row.categoryId(),row.categoryName()),row.amount(),BigDecimal::add);
            }
        }
        return new ReimbursementCash(money(received),money(paid),cashCategoryLines(receivedCategories),
                cashCategoryLines(paidCategories),money(unallocatedReceived),money(unallocatedPaid));
    }
    private List<Line> cashCategoryLines(Map<CashCategory,BigDecimal> amounts) {
        return amounts.entrySet().stream().sorted(Comparator.comparing((Map.Entry<CashCategory,BigDecimal> row)->
                        row.getValue()).reversed().thenComparing(row->row.getKey().name()))
                .map(row->new Line(row.getKey().name(),money(row.getValue()))).toList();
    }

    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public MonthlyReport report(long userId, int year, int month) {
        validateMonth(year,month);
        Instant start=getMonthStart(YearMonth.of(year,month));
        Instant end=getMonthStart(YearMonth.of(year,month).plusMonths(1));
        ReimbursementCash matchedCash=reimbursementCash(userId,start,end);
        CashTotals interestCash=loanInterest(userId,start,end);
        var summary = getMonthlySummary(userId, year, month);
        var income = summary.getTotalIncome();
        var savings = summary.getNetSavings();
        var rate = income.signum() > 0 ? savings.movePointRight(2)
                .divide(income, 2, java.math.RoundingMode.HALF_UP).toPlainString() : null;
        var categoryLines = getCategoryExpenses(userId, year, month).stream()
                .map(row -> new Line(row.getCategoryName(), money(row.getTotalSpent()))).toList();
        var merchantLines = breakdowns(userId, year, month).merchants().stream()
                .map(row -> new Line(row.name(), money(row.amount()))).toList();
        int months = Math.min(6, (year - 2000) * 12 + month);
        var trend = getMonthlyTrends(userId, year, month, months).stream()
                .map(row -> new Trend(row.getYear(), row.getMonth(), money(row.getTotalIncome()), money(row.getNetExpenses())))
                .toList();
        return new MonthlyReport(year, month, money(income), money(summary.getTotalExpenses()),
                money(summary.getTotalRefunds()), money(summary.getNetExpenses()), money(savings), rate,
                categoryLines, merchantLines, trend,
                personalCost(userId,start,end,summary.getTotalExpenses(),new BigDecimal(matchedCash.paid())),
                matchedCash,
                new LoanInterest(money(interestCash.received()),money(interestCash.paid())));
    }

    public record RangeAnalytics(MonthlySummaryResponse summary, List<CategoryExpenseResponse> categories) {}
    public record Period(LocalDate from, LocalDate through, MonthlySummaryResponse totals) {}

    @Transactional(readOnly = true)
    public RangeAnalytics range(Long userId, LocalDate from, LocalDate through) {
        validateRange(from, through, 366);
        var start = from.atStartOfDay(ZONE).toInstant();
        var end = through.plusDays(1).atStartOfDay(ZONE).toInstant();
        return new RangeAnalytics(summarize(userId, from.getYear(), from.getMonthValue(), start, end),
                categories(userId, start, end));
    }

    @Transactional(readOnly = true)
    public List<Period> periods(Long userId, LocalDate from, LocalDate through, boolean weekly) {
        validateRange(from, through, weekly ? 366 : 31);
        List<Period> periods = new ArrayList<>();
        for (var day = from; !day.isAfter(through); ) {
            var next = day.plusDays(weekly ? 7 : 1);
            if (next.isAfter(through.plusDays(1))) next = through.plusDays(1);
            periods.add(new Period(day, next.minusDays(1), summarize(userId, day.getYear(), day.getMonthValue(),
                    day.atStartOfDay(ZONE).toInstant(), next.atStartOfDay(ZONE).toInstant())));
            day = next;
        }
        return periods;
    }

    public record Breakdowns(List<SpendingTotal> merchants, List<SpendingTotal> groups) {}

    @Transactional(readOnly = true)
    public Breakdowns breakdowns(Long userId, int year, int month) {
        validateMonth(year, month);
        var selected = YearMonth.of(year, month);
        var start = getMonthStart(selected);
        var end = getMonthStart(selected.plusMonths(1));
        Map<String, BigDecimal> totals = new HashMap<>();
        transactionRepository.merchantExpenses(userId, TransactionType.EXPENSE, start, end)
                .forEach(item -> totals.merge(item.name(), item.amount(), BigDecimal::add));
        refundRepository.merchantRefunds(userId, start, end)
                .forEach(item -> totals.merge(item.name(), item.amount().negate(), BigDecimal::add));
        var merchants = totals.entrySet().stream().map(item -> new SpendingTotal(item.getKey(), item.getValue()))
                .sorted(Comparator.comparing(SpendingTotal::amount).reversed().thenComparing(SpendingTotal::name)).toList();
        return new Breakdowns(merchants, sharedExpenses.groupSpending(userId, start, end));
    }

    private void validateRange(LocalDate from, LocalDate through, int maxDays) {
        if (from.getYear() < 2000 || through.getYear() > 2100 || from.isAfter(through) ||
                ChronoUnit.DAYS.between(from, through) >= maxDays) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select a date range of up to " + maxDays + " days");
        }
    }

    // ==========================================
    // 3. MONTHLY INCOME & EXPENSE TRENDS
    // ==========================================


    @Transactional(readOnly = true)
    public List<MonthlyTrendResponse> getMonthlyTrends(
            Long userId,
            int year,
            int month,
            int months) {

        validateMonth(year, month);

        if (months < 1 || months > 12) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Months must be between 1 and 12"
            );
        }

        YearMonth endMonth = YearMonth.of(year, month);

        List<MonthlyTrendResponse> trends =
                new ArrayList<>();

        for (int i = months - 1; i >= 0; i--) {

            YearMonth currentMonth =
                    endMonth.minusMonths(i);

            Instant start = getMonthStart(currentMonth);

            Instant end = getMonthStart(
                    currentMonth.plusMonths(1)
            );

            // 1. Calculate monthly income
            BigDecimal income =
                    transactionRepository
                            .sumByUserAndTypeAndDateRange(
                                    userId,
                                    TransactionType.INCOME,
                                    start,
                                    end
                            );

            // 2. Calculate gross expenses
            BigDecimal expenses =
                    transactionRepository
                            .sumByUserAndTypeAndDateRange(
                                    userId,
                                    TransactionType.EXPENSE,
                                    start,
                                    end
                            );

            // 3. Calculate refunds received
            BigDecimal refunds =
                    refundRepository
                            .sumRefundsByUserAndDateRange(
                                    userId,
                                    start,
                                    end
                            );

            var interest=loanInterest(userId,start,end);
            income = zeroIfNull(income).add(interest.received());
            expenses = zeroIfNull(expenses).add(interest.paid());
            refunds = zeroIfNull(refunds);

            // 4. Calculate net spending
            BigDecimal netExpenses =
                    expenses.subtract(refunds);

            // 5. Create monthly response
            MonthlyTrendResponse trend =
                    new MonthlyTrendResponse(
                            currentMonth.getYear(),
                            currentMonth.getMonthValue(),
                            income,
                            expenses
                    );

            // 6. Include refund calculations
            trend.setTotalRefunds(refunds);
            trend.setNetExpenses(netExpenses);

            trends.add(trend);
        }

        return trends;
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

    private Instant getMonthStart(YearMonth month) {

        return month
                .atDay(1)
                .atStartOfDay(ZONE)
                .toInstant();
    }

    private BigDecimal zeroIfNull(BigDecimal amount) {

        return amount == null
                ? BigDecimal.ZERO
                : amount;
    }
}
