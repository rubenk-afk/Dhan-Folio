
package com.pennypilot.dto;

import java.math.BigDecimal;
import java.math.BigDecimal;

public class MonthlyTrendResponse {

    private final int year;
    private final int month;
    private final BigDecimal totalIncome;
    private final BigDecimal totalExpenses;

    private BigDecimal totalRefunds = BigDecimal.ZERO;
    private BigDecimal netExpenses = BigDecimal.ZERO;

    public BigDecimal getNetExpenses() {
        return netExpenses;
    }

    public void setNetExpenses(BigDecimal netExpenses) {
        this.netExpenses = netExpenses;
    }

    public BigDecimal getTotalRefunds() {
        return totalRefunds;
    }

    public void setTotalRefunds(BigDecimal totalRefunds) {
        this.totalRefunds = totalRefunds;
    }

    public MonthlyTrendResponse(
            int year,
            int month,
            BigDecimal totalIncome,
            BigDecimal totalExpenses) {

        this.year = year;
        this.month = month;
        this.totalIncome = totalIncome;
        this.totalExpenses = totalExpenses;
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
}
