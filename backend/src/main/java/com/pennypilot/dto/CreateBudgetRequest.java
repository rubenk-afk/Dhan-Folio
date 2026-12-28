
package com.pennypilot.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public class CreateBudgetRequest {

    @NotNull(message = "Category ID is required")
    @Positive(message = "Category ID must be positive")
    private Long categoryId;

    @Min(value = 2000, message = "Invalid budget year")
    @Max(value = 2100, message = "Invalid budget year")
    private int year;

    @Min(value = 1, message = "Month must be between 1 and 12")
    @Max(value = 12, message = "Month must be between 1 and 12")
    private int month;

    @NotNull(message = "Budget limit is required")
    @DecimalMin(
            value = "0.01",
            message = "Budget limit must be greater than zero"
    )
    @jakarta.validation.constraints.Digits(integer=17, fraction=2)
    private BigDecimal limitAmount;
    private com.pennypilot.entity.RolloverMode rolloverMode;
    private java.time.LocalDate periodStart;
    private java.time.LocalDate periodEnd;
    @jakarta.validation.constraints.Digits(integer=17,fraction=2)
    @DecimalMin("0.00")
    private BigDecimal plannedAmount;
    public com.pennypilot.entity.RolloverMode getRolloverMode() { return rolloverMode; }
    public void setRolloverMode(com.pennypilot.entity.RolloverMode value) { rolloverMode=value; }
    public java.time.LocalDate getPeriodStart() { return periodStart; }
    public void setPeriodStart(java.time.LocalDate value) { periodStart=value; }
    public java.time.LocalDate getPeriodEnd() { return periodEnd; }
    public void setPeriodEnd(java.time.LocalDate value) { periodEnd=value; }
    public BigDecimal getPlannedAmount() { return plannedAmount; }
    public void setPlannedAmount(BigDecimal value) { plannedAmount=value; }

    public CreateBudgetRequest() {
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    public int getYear() {
        return year;
    }

    public void setYear(int year) {
        this.year = year;
    }

    public int getMonth() {
        return month;
    }

    public void setMonth(int month) {
        this.month = month;
    }

    public BigDecimal getLimitAmount() {
        return limitAmount;
    }

    public void setLimitAmount(BigDecimal limitAmount) {
        this.limitAmount = limitAmount;
    }
}
