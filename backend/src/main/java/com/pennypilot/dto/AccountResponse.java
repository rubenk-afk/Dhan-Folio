
package com.pennypilot.dto;

import com.pennypilot.entity.AccountType;
import java.math.BigDecimal;

public class AccountResponse {

    private final Long id;
    private final String name;
    private final AccountType type;
    private final String currency;
    private final BigDecimal balance;
    private final String provider;
    private final BigDecimal openingBalance;
    private final java.time.Instant createdAt;
    private final boolean archived;

    public AccountResponse(
            Long id,
            String name,
            AccountType type, String currency,
            BigDecimal balance, String provider, BigDecimal openingBalance, java.time.Instant createdAt, boolean archived) {

        this.id = id;
        this.name = name;
        this.type = type;
        this.currency=currency;
        this.balance = balance;
        this.provider = provider;
        this.openingBalance = openingBalance;
        this.createdAt = createdAt;
        this.archived = archived;
    }

    public String getCurrency(){return currency;}

    public String getExactBalance() { return balance.toPlainString(); }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public AccountType getType() {
        return type;
    }

    public BigDecimal getBalance() {
        return balance;
    }
    public String getProvider() { return provider; }
    public BigDecimal getOpeningBalance() { return openingBalance; }
    public java.time.Instant getCreatedAt() { return createdAt; }
    public boolean isArchived() { return archived; }
}
