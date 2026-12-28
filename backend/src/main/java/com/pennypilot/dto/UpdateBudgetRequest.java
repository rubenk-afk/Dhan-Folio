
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
    private com.pennypilot.entity.RolloverMode rolloverMode;
    private java.time.LocalDate periodStart;
    private java.time.LocalDate periodEnd;
    private Boolean calendarPeriod;
    @jakarta.validation.constraints.Digits(integer=17,fraction=2)
    @DecimalMin("0.00")
    private BigDecimal plannedAmount;
    public com.pennypilot.entity.RolloverMode getRolloverMode() { return rolloverMode; }
    public void setRolloverMode(com.pennypilot.entity.RolloverMode value) { rolloverMode=value; }
    public java.time.LocalDate getPeriodStart() { return periodStart; }
    public void setPeriodStart(java.time.LocalDate value) { periodStart=value; }
    public java.time.LocalDate getPeriodEnd() { return periodEnd; }
    public void setPeriodEnd(java.time.LocalDate value) { periodEnd=value; }
    public Boolean getCalendarPeriod() { return calendarPeriod; }
    public void setCalendarPeriod(Boolean value) { calendarPeriod=value; }
    public BigDecimal getPlannedAmount() { return plannedAmount; }
    public void setPlannedAmount(BigDecimal value) { plannedAmount=value; }

    public UpdateBudgetRequest() {
    }

    public BigDecimal getLimitAmount() {
        return limitAmount;
    }

    public void setLimitAmount(BigDecimal limitAmount) {
        this.limitAmount = limitAmount;
    }
}
