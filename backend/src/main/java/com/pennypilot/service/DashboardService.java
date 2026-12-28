package com.pennypilot.service;

import com.pennypilot.entity.AccountType;
import com.pennypilot.entity.TransactionType;
import com.pennypilot.repository.AccountRepository;
import com.pennypilot.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardService {
    private final AccountRepository accounts;
    private final TransactionRepository transactions;

    public DashboardService(AccountRepository accounts, TransactionRepository transactions) {
        this.accounts = accounts;
        this.transactions = transactions;
    }

    // Decimal strings preserve the full DECIMAL(19,2) range in JavaScript.
    public record Balance(String id, String name, AccountType type, String currency, String balance) {}
    public record Activity(String id, TransactionType type, String description, String amount,
                           Instant occurredAt, String sourceId, String destinationId) {}
    public record Snapshot(String total, List<Balance> accounts, List<Activity> recent) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot load(long userId) {
        var active = accounts.findByUser_IdAndArchivedFalse(userId);
        // Balances already include transfers, refunds and reconciliations.
        boolean mixed=active.stream().anyMatch(a->!a.getCurrency().equals(a.getUser().getLedgerCurrency()));
        var total = mixed?null:active.stream().map(a -> a.getBalance()).reduce(BigDecimal.ZERO, BigDecimal::add);
        var balances = active.stream()
                .map(a -> new Balance(a.getId().toString(), a.getName(), a.getType(), a.getCurrency(), money(a.getBalance())))
                .sorted(Comparator.comparing(Balance::name).thenComparing(Balance::id))
                .toList();
        var recent = transactions.findTop20ByUser_IdOrderByOccurredAtDescIdDesc(userId).stream()
                .map(t -> new Activity(t.getId().toString(), t.getType(), t.getDescription(),
                        money(t.getAmount()), t.getOccurredAt(),
                        t.getSourceAccount() == null ? null : t.getSourceAccount().getId().toString(),
                        t.getDestinationAccount() == null ? null : t.getDestinationAccount().getId().toString()))
                .toList();
        return new Snapshot(total==null?null:money(total), balances, recent);
    }

    private static String money(BigDecimal value) {
        return value.setScale(2).toPlainString();
    }
}
