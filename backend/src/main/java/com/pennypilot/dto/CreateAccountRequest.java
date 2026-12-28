
package com.pennypilot.dto;

import com.pennypilot.entity.AccountType;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public class CreateAccountRequest {

    @NotBlank
    @Size(max = 100)
    private String name;

    @NotNull
    private AccountType type;

    @NotNull
    @DecimalMin("0.00")
    @Digits(integer = 17, fraction = 2)
    private BigDecimal initialBalance;

    @Size(max = 120)
    private String provider;
    @Pattern(regexp="INR|USD|EUR|GBP|AED")
    private String currency;
    public String getCurrency(){return currency;}
    public void setCurrency(String value){currency=value;}

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }

    public CreateAccountRequest() {
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public AccountType getType() {
        return type;
    }

    public void setType(AccountType type) {
        this.type = type;
    }

    public BigDecimal getInitialBalance() {
        return initialBalance;
    }

    public void setInitialBalance(BigDecimal initialBalance) {
        this.initialBalance = initialBalance;
    }
}
