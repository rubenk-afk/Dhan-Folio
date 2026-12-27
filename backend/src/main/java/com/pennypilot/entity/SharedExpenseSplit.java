
package com.pennypilot.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(
        name = "shared_expense_splits",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_expense_participant",
                        columnNames = {
                                "shared_expense_id",
                                "participant_key"
                        }
                )
        }
)
public class SharedExpenseSplit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "shared_expense_id",
            nullable = false
    )
    private SharedExpense sharedExpense;

    // OWNER means the group owner.
    // FRIEND:{id} means a particular friend.
    @Column(
            name = "participant_key",
            nullable = false,
            length = 64
    )
    private String participantKey;

    // Null for the owner.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "friend_id")
    private Friend friend;

    @Column(
            nullable = false,
            precision = 19,
            scale = 2
    )
    private BigDecimal amount;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    public void onCreate() {
        createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public SharedExpense getSharedExpense() {
        return sharedExpense;
    }

    public void setSharedExpense(
            SharedExpense sharedExpense) {

        this.sharedExpense = sharedExpense;
    }

    public String getParticipantKey() {
        return participantKey;
    }

    public void setParticipantKey(String participantKey) {
        this.participantKey = participantKey;
    }

    public Friend getFriend() {
        return friend;
    }

    public void setFriend(Friend friend) {
        this.friend = friend;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
