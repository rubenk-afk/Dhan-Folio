
package com.pennypilot.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(
        name = "group_settlements",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_group_settlement_request",
                        columnNames = {"group_id", "client_request_id"}
                )
        },
        indexes = {
                @Index(
                        name = "idx_settlement_group",
                        columnList = "group_id"
                ),
                @Index(
                        name = "idx_settlement_owner",
                        columnList = "owner_id"
                )
        }
)
public class GroupSettlement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id", nullable = false)
    private ExpenseGroup expenseGroup;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    // Null means the group owner is paying.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "from_friend_id")
    private Friend fromFriend;

    // Null means the group owner receives the payment.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "to_friend_id")
    private Friend toFriend;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "linked_transaction_id", unique = true)
    private Transaction linkedTransaction;

    public Transaction getLinkedTransaction() { return linkedTransaction; }
    public void setLinkedTransaction(Transaction transaction) { linkedTransaction = transaction; }

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(length = 255)
    private String note;

    // Prevents duplicate requests from recording
    // the same repayment multiple times.
    @Column(
            name = "client_request_id",
            nullable = false,
            length = 36,
            updatable = false
    )
    private String clientRequestId;

    @Column(nullable = false)
    private Instant settledAt;

    @Column(nullable = false)
    private boolean voided = false;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    public void onCreate() {

        Instant now = Instant.now();

        if (settledAt == null) {
            settledAt = now;
        }

        if (createdAt == null) {
            createdAt = now;
        }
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

    public Friend getFromFriend() {
        return fromFriend;
    }

    public void setFromFriend(Friend fromFriend) {
        this.fromFriend = fromFriend;
    }

    public Friend getToFriend() {
        return toFriend;
    }

    public void setToFriend(Friend toFriend) {
        this.toFriend = toFriend;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public String getClientRequestId() {
        return clientRequestId;
    }

    public void setClientRequestId(String clientRequestId) {
        this.clientRequestId = clientRequestId;
    }

    public Instant getSettledAt() {
        return settledAt;
    }

    public void setSettledAt(Instant settledAt) {
        this.settledAt = settledAt;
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
}
