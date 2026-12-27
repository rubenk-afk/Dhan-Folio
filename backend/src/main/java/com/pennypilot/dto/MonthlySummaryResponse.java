
package com.pennypilot.dto;

import java.math.BigDecimal;

public class MonthlySummaryResponse {

    private final int year;
    private final int month;

    private final BigDecimal totalIncome;
    private final BigDecimal totalExpenses;
    private final BigDecimal totalRefunds;
    private final BigDecimal netExpenses;
    private final BigDecimal netSavings;

    public MonthlySummaryResponse(
            int year,
            int month,
            BigDecimal totalIncome,
            BigDecimal totalExpenses,
            BigDecimal totalRefunds,
            BigDecimal netExpenses,
            BigDecimal netSavings) {

        this.year = year;
        this.month = month;
        this.totalIncome = totalIncome;
        this.totalExpenses = totalExpenses;
        this.totalRefunds = totalRefunds;
        this.netExpenses = netExpenses;
        this.netSavings = netSavings;
    }

    public int getYear() {
        return year;
    }

    public int getMonth() {
        return month;
    }

    public BigDecimal getTotalIncome() {
        return totalIncome;
    }

    public BigDecimal getTotalExpenses() {
        return totalExpenses;
    }

    public BigDecimal getTotalRefunds() {
        return totalRefunds;
    }

    public BigDecimal getNetExpenses() {
        return netExpenses;
    }

    public BigDecimal getNetSavings() {
        return netSavings;
    }
}
