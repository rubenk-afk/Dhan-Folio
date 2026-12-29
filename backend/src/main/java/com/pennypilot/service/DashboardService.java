package com.pennypilot.service;

import com.pennypilot.entity.AccountType;
import com.pennypilot.entity.TransactionType;
import com.pennypilot.repository.AccountRepository;
import com.pennypilot.repository.TransactionRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardService {
    private final AccountRepository accounts;
    private final TransactionRepository transactions;
    private final JdbcClient jdbc;
    private final ValuationRateService valuationRates;

    public DashboardService(AccountRepository accounts, TransactionRepository transactions,
                            JdbcClient jdbc,ValuationRateService valuationRates) {
        this.accounts = accounts;
        this.transactions = transactions;
        this.jdbc=jdbc;
        this.valuationRates=valuationRates;
    }

    // Decimal strings preserve the full DECIMAL(19,2) range in JavaScript.
    public record Balance(String id, String name, AccountType type, String currency, String balance,
                          String ledgerValue,String valuationRate,LocalDate rateDate,Instant rateRecordedAt,String valuationStatus) {}
    public record Activity(String id, TransactionType type, String description, String amount,
                           String nativeAmount,String nativeCurrency,Instant occurredAt, String sourceId, String destinationId) {}
    public record Snapshot(String total,String ledgerCurrency,boolean estimated,List<Balance> accounts, List<Activity> recent) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot load(long userId) {
        var active = accounts.findByUser_IdAndArchivedFalse(userId);
        String ledger=jdbc.sql("SELECT ledger_currency FROM users WHERE id=:user")
                .param("user",userId).query(String.class).single();
        var latest=valuationRates.latest(userId);
        LocalDate freshnessBoundary=LocalDate.now(ValuationRateService.ZONE).minusDays(ValuationRateService.FRESH_DAYS);
        // Balances already include transfers, refunds and reconciliations.
        boolean mixed=active.stream().anyMatch(a->!a.getCurrency().equals(ledger));
        var balances = active.stream()
                .map(a -> {
                    if(a.getCurrency().equals(ledger))return new Balance(a.getId().toString(),a.getName(),a.getType(),
                            a.getCurrency(),money(a.getBalance()),money(a.getBalance()),null,null,null,"NATIVE");
                    var rate=latest.get(a.getCurrency());
                    if(rate==null || !rate.ledgerCurrency().equals(ledger))return new Balance(a.getId().toString(),a.getName(),a.getType(),
                            a.getCurrency(),money(a.getBalance()),null,null,null,null,"MISSING");
                    if(rate.rateDate().isBefore(freshnessBoundary))return new Balance(a.getId().toString(),a.getName(),a.getType(),
                            a.getCurrency(),money(a.getBalance()),null,rate.ledgerPerUnit(),rate.rateDate(),rate.recordedAt(),"STALE");
                    BigDecimal converted=a.getBalance().multiply(new BigDecimal(rate.ledgerPerUnit()))
                            .setScale(2,RoundingMode.HALF_UP);
                    return new Balance(a.getId().toString(),a.getName(),a.getType(),a.getCurrency(),money(a.getBalance()),
                            money(converted),rate.ledgerPerUnit(),rate.rateDate(),rate.recordedAt(),"CURRENT");
                })
                .sorted(Comparator.comparing(Balance::name).thenComparing(Balance::id))
                .toList();
        boolean complete=balances.stream().allMatch(a->a.ledgerValue()!=null);
        var total=complete?balances.stream().map(a->new BigDecimal(a.ledgerValue())).reduce(BigDecimal.ZERO,BigDecimal::add):null;
        var recent = transactions.findTop20ByUser_IdOrderByOccurredAtDescIdDesc(userId).stream()
                .map(t -> new Activity(t.getId().toString(), t.getType(), t.getDescription(),
                        money(t.getAmount()), t.getNativeAmount()==null?null:money(t.getNativeAmount()),
                        t.getNativeCurrency(),t.getOccurredAt(),
                        t.getSourceAccount() == null ? null : t.getSourceAccount().getId().toString(),
                        t.getDestinationAccount() == null ? null : t.getDestinationAccount().getId().toString()))
                .toList();
        return new Snapshot(total==null?null:money(total),ledger,mixed,balances,recent);
    }

    private static String money(BigDecimal value) {
        return value.setScale(2).toPlainString();
    }
}
