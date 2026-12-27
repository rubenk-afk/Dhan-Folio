
package com.pennypilot.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(
        name = "shared_expenses",
        indexes = {
                @Index(
                        name = "idx_shared_expense_group",
                        columnList = "group_id"
                ),
                @Index(
                        name = "idx_shared_expense_owner",
                        columnList = "owner_id"
                )
        }
)
public class SharedExpense {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id", nullable = false)
    private ExpenseGroup expenseGroup;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(length = 500)
    private String description;

    @Column(
            nullable = false,
            precision = 19,
            scale = 2
    )
    private BigDecimal amount;

    // Null means the group owner paid.
    // Otherwise a friend paid.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "paid_by_friend_id")
    private Friend paidByFriend;

    // Optional connection to an existing
    // personal EXPENSE transaction.
    //
    // Linking prevents double counting later.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(
            name = "source_transaction_id",
            unique = true
    )
    private Transaction sourceTransaction;

    @Column(length = 12)
    private String splitMode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    @Column(nullable = false)
    private Instant spentAt;

    // Voiding preserves financial history.
    @Column(nullable = false)
    private boolean voided = false;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @PrePersist
    public void onCreate() {

        Instant now = Instant.now();

        if (spentAt == null) {
            spentAt = now;
        }

        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    public void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public ExpenseGroup getExpenseGroup() {
        return expenseGroup;
    }

    public void setExpenseGroup(ExpenseGroup expenseGroup) {
        this.expenseGroup = expenseGroup;
    }

    public User getOwner() {
        return owner;
    }

    public void setOwner(User owner) {
        this.owner = owner;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public Friend getPaidByFriend() {
        return paidByFriend;
    }

    public void setPaidByFriend(Friend paidByFriend) {
        this.paidByFriend = paidByFriend;
    }

    public Transaction getSourceTransaction() {
        return sourceTransaction;
    }

    public void setSourceTransaction(Transaction sourceTransaction) {
        this.sourceTransaction = sourceTransaction;
    }

    public String getSplitMode() {
        return splitMode;
    }

    public void setSplitMode(String splitMode) {
        this.splitMode = splitMode;
    }

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
    }

    public Instant getSpentAt() {
        return spentAt;
    }

    public void setSpentAt(Instant spentAt) {
        this.spentAt = spentAt;
    }

    public boolean isVoided() {
        return voided;
    }

    public void setVoided(boolean voided) {
        this.voided = voided;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
