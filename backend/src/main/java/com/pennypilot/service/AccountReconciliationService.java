package com.pennypilot.service;

import com.pennypilot.entity.AccountType;
import com.pennypilot.repository.AccountRepository;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class AccountReconciliationService {
    private final AccountRepository accounts;
    private final JdbcClient jdbc;

    public AccountReconciliationService(AccountRepository accounts, JdbcClient jdbc) {
        this.accounts = accounts;
        this.jdbc = jdbc;
    }

    public record Request(@NotNull UUID requestId,
                          @NotNull @DecimalMin("0.00") @Digits(integer = 17, fraction = 2) BigDecimal expectedBalance,
                          @NotNull @DecimalMin("0.00") @Digits(integer = 17, fraction = 2) BigDecimal actualBalance,
                          @Size(max = 255) String note) {}

    public record Entry(BigDecimal beforeBalance, BigDecimal afterBalance, String note, Instant createdAt) {}

    @Transactional
    public Entry reconcile(long userId, long accountId, Request input) {
        // Serialize adjustments with ledger writes and other reconciliation requests.
        jdbc.sql("SELECT id FROM users WHERE id=:user FOR UPDATE").param("user",userId).query(Long.class)
                .optional().orElseThrow(AccountReconciliationService::missing);
        jdbc.sql("SELECT id FROM accounts WHERE id=:id AND user_id=:user FOR UPDATE")
                .param("id",accountId).param("user",userId).query(Long.class)
                .optional().orElseThrow(AccountReconciliationService::missing);
        var account = accounts.findByIdAndUser_Id(accountId, userId).orElseThrow(AccountReconciliationService::missing);
        String note = input.note() == null || input.note().isBlank() ? null : input.note().trim();
        var existing = jdbc.sql("SELECT before_balance, after_balance, note, created_at FROM account_reconciliations WHERE account_id = :id AND request_id = :key")
                .param("id", accountId).param("key", input.requestId().toString())
                .query(AccountReconciliationService::readEntry).optional().orElse(null);
        if (existing != null) {
            if (existing.beforeBalance().compareTo(input.expectedBalance()) != 0 ||
                    existing.afterBalance().compareTo(input.actualBalance()) != 0 || !Objects.equals(existing.note(), note)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Request already used for a different adjustment");
            }
            return existing;
        }
        if (account.isArchived() || account.getType() == AccountType.CREDIT_CARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This account cannot be reconciled");
        }
        if (account.getBalance().compareTo(input.expectedBalance()) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Balance changed; refresh it before reconciling");
        }
        var entry = new Entry(input.expectedBalance(), input.actualBalance(), note,
                Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
        jdbc.sql("""
                INSERT INTO account_reconciliations (account_id, request_id, before_balance, after_balance, note, created_at)
                VALUES (:id, :key, :before, :after, :note, :createdAt)
                """).param("id", accountId).param("key", input.requestId().toString()).param("before", entry.beforeBalance())
                .param("after", entry.afterBalance()).param("note", note)
                .param("createdAt", java.time.LocalDateTime.ofInstant(entry.createdAt(), java.time.ZoneOffset.UTC)).update();
        account.setBalance(entry.afterBalance());
        return entry;
    }

    @Transactional(readOnly = true)
    public List<Entry> history(long userId, long accountId) {
        if (!accounts.existsByIdAndUser_Id(accountId, userId)) throw missing();
        return jdbc.sql("""
                SELECT before_balance, after_balance, note, created_at FROM account_reconciliations
                WHERE account_id = :id ORDER BY created_at DESC, id DESC LIMIT 100
                """).param("id", accountId).query(AccountReconciliationService::readEntry).list();
    }

    private static Entry readEntry(java.sql.ResultSet row, int ignored) throws java.sql.SQLException {
        return new Entry(row.getBigDecimal(1), row.getBigDecimal(2), row.getString(3),
                row.getObject(4, java.time.LocalDateTime.class).toInstant(java.time.ZoneOffset.UTC));
    }

    private static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found");
    }
}
