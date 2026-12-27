
package com.pennypilot.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public class UpdateBudgetRequest {

    @NotNull(message = "Budget limit is required")
    @DecimalMin(
            value = "0.01",
            message = "Budget limit must be greater than zero"
    )
    @jakarta.validation.constraints.Digits(integer=17, fraction=2)
    private BigDecimal limitAmount;

    public UpdateBudgetRequest() {
    }

    public BigDecimal getLimitAmount() {
        return limitAmount;
    }

    public void setLimitAmount(BigDecimal limitAmount) {
        this.limitAmount = limitAmount;
    }
}
