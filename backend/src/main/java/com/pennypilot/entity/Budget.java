
package com.pennypilot.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(
        name = "budgets",
        uniqueConstraints = @UniqueConstraint(
                columnNames = {
                        "user_id",
                        "category_id",
                        "budget_year",
                        "budget_month"
                }
        )
)
public class Budget {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(name = "budget_year", nullable = false)
    private int year;

    @Column(name = "budget_month", nullable = false)
    private int month;

    @Column(
            name = "limit_amount",
            nullable = false,
            precision = 19,
            scale = 2
    )
    private BigDecimal limitAmount;

    @Enumerated(EnumType.STRING)
    @Column(name="rollover_mode",nullable=false,length=16)
    private RolloverMode rolloverMode=RolloverMode.NONE;
    @Column(name="period_start")
    private java.time.LocalDate periodStart;
    @Column(name="period_end")
    private java.time.LocalDate periodEnd;
    @Column(name="planned_amount",nullable=false,precision=19,scale=2)
    private BigDecimal plannedAmount=BigDecimal.ZERO;
    public RolloverMode getRolloverMode() { return rolloverMode; }
    public void setRolloverMode(RolloverMode value) { rolloverMode=value; }
    public java.time.LocalDate getPeriodStart() { return periodStart; }
    public void setPeriodStart(java.time.LocalDate value) { periodStart=value; }
    public java.time.LocalDate getPeriodEnd() { return periodEnd; }
    public void setPeriodEnd(java.time.LocalDate value) { periodEnd=value; }
    public BigDecimal getPlannedAmount() { return plannedAmount; }
    public void setPlannedAmount(BigDecimal value) { plannedAmount=value; }

    public Budget() {
    }

    public Long getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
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
