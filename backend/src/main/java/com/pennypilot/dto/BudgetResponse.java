
package com.pennypilot.dto;

import java.math.BigDecimal;

public class BudgetResponse {

    private final Long id;
    private final Long categoryId;
    private final String categoryName;

    private final int year;
    private final int month;

    private final BigDecimal limitAmount;

    // Net spending after refunds
    private final BigDecimal spentAmount;

    private final BigDecimal remainingAmount;
    private final BigDecimal percentageUsed;

    // Additional refund-aware fields
    private final BigDecimal grossSpentAmount;
    private final BigDecimal refundedAmount;
    private String rolloverMode="NONE";
    private java.time.LocalDate periodStart;
    private java.time.LocalDate periodEnd;
    private BigDecimal carryIn=BigDecimal.ZERO;
    private BigDecimal effectiveLimit=BigDecimal.ZERO;
    private BigDecimal plannedAmount=BigDecimal.ZERO;
    private BigDecimal projectedSpending=BigDecimal.ZERO;
    private BigDecimal dailyAllowance=BigDecimal.ZERO;
    private String pacingStatus="ON_TRACK";
    private String spendingBasis="CASH_BASED";
    public void setSpendingBasis(String basis) { spendingBasis=basis; }
    public String getSpendingBasis() { return spendingBasis; }
    public void setPlanning(String mode,java.time.LocalDate start,java.time.LocalDate end,
            BigDecimal carry,BigDecimal effective,BigDecimal planned,BigDecimal projected,BigDecimal daily,String pacing) {
        rolloverMode=mode;periodStart=start;periodEnd=end;carryIn=carry;
        effectiveLimit=effective;plannedAmount=planned;projectedSpending=projected;dailyAllowance=daily;
        pacingStatus=pacing;
    }
    public String getRolloverMode() { return rolloverMode; }
    public java.time.LocalDate getPeriodStart() { return periodStart; }
    public java.time.LocalDate getPeriodEnd() { return periodEnd; }
    public String getExactCarryIn() { return carryIn.setScale(2).toPlainString(); }
    public String getExactEffectiveLimit() { return effectiveLimit.setScale(2).toPlainString(); }
    public String getExactPlanned() { return plannedAmount.setScale(2).toPlainString(); }
    public String getExactProjected() { return projectedSpending.setScale(2).toPlainString(); }
    public String getExactDailyAllowance() { return dailyAllowance.setScale(2,java.math.RoundingMode.HALF_UP).toPlainString(); }
    public String getPacingStatus() { return pacingStatus; }

    // Existing constructor kept for compatibility
    public BudgetResponse(
            Long id,
            Long categoryId,
            String categoryName,
            int year,
            int month,
            BigDecimal limitAmount,
            BigDecimal spentAmount,
            BigDecimal remainingAmount,
            BigDecimal percentageUsed) {

        this(
                id,
                categoryId,
                categoryName,
                year,
                month,
                limitAmount,
                spentAmount,
                remainingAmount,
                percentageUsed,
                spentAmount,
                BigDecimal.ZERO
        );
    }

    // Refund-aware constructor
    public BudgetResponse(
            Long id,
            Long categoryId,
            String categoryName,
            int year,
            int month,
            BigDecimal limitAmount,
            BigDecimal spentAmount,
            BigDecimal remainingAmount,
            BigDecimal percentageUsed,
            BigDecimal grossSpentAmount,
            BigDecimal refundedAmount) {

        this.id = id;
        this.categoryId = categoryId;
        this.categoryName = categoryName;
        this.year = year;
        this.month = month;
        this.limitAmount = limitAmount;

        this.spentAmount = spentAmount;
        this.remainingAmount = remainingAmount;
        this.percentageUsed = percentageUsed;

        this.grossSpentAmount = grossSpentAmount;
        this.refundedAmount = refundedAmount;
    }

    public String getExactLimit() { return limitAmount.setScale(2).toPlainString(); }
    public String getExactSpent() { return spentAmount.setScale(2).toPlainString(); }
    public String getExactRemaining() { return remainingAmount.setScale(2).toPlainString(); }
    public String getExactGross() { return grossSpentAmount.setScale(2).toPlainString(); }
    public String getExactRefunded() { return refundedAmount.setScale(2).toPlainString(); }

    public Long getId() {
        return id;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public int getYear() {
        return year;
    }

    public int getMonth() {
        return month;
    }

    public BigDecimal getLimitAmount() {
        return limitAmount;
    }

    public BigDecimal getSpentAmount() {
        return spentAmount;
    }

    public BigDecimal getRemainingAmount() {
        return remainingAmount;
    }

    public BigDecimal getPercentageUsed() {
        return percentageUsed;
    }

    public BigDecimal getGrossSpentAmount() {
        return grossSpentAmount;
    }

    public BigDecimal getRefundedAmount() {
        return refundedAmount;
    }
}
