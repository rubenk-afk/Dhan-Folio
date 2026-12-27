package com.pennypilot.entity;

import com.pennypilot.dto.UpiCaptureDirection;
import com.pennypilot.dto.UpiCaptureStatus;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "upi_captures",
    uniqueConstraints = @UniqueConstraint(name = "uk_upi_captures_user_event", columnNames = {"user_id", "client_event_id"}),
    indexes = {
        @Index(name = "idx_upi_captures_user_status_received", columnList = "user_id,status,received_at"),
        @Index(name = "idx_upi_captures_user_reference", columnList = "user_id,reference_id")
    })
public class UpiCapture {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "client_event_id", nullable = false, updatable = false, length = 36)
    private String clientEventId;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private UpiCaptureDirection direction;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(length = 120)
    private String counterparty;

    @Column(name = "source_package", nullable = false, length = 180)
    private String sourcePackage;

    @Column(name = "reference_id", length = 80)
    private String referenceId;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24)
    private UpiCaptureStatus status = UpiCaptureStatus.PENDING_REVIEW;

    // Informational suggestion, not a trusted bank identifier.
    @Column(name = "possible_duplicate_of_capture_id")
    private Long possibleDuplicateOfCaptureId;

    // One confirmed capture per personal transaction.
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "linked_transaction_id", unique = true)
    private Transaction linkedTransaction;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Instant receivedAt;

    @PrePersist
    public void onCreate() {
        if (receivedAt == null) receivedAt = Instant.now();
        if (status == null) status = UpiCaptureStatus.PENDING_REVIEW;
    }

    public Long getId() { return id; }
    public User getUser() { return user; }
    public void setUser(User user) { this.user = user; }
    public String getClientEventId() { return clientEventId; }
    public void setClientEventId(String clientEventId) { this.clientEventId = clientEventId; }
    public UpiCaptureDirection getDirection() { return direction; }
    public void setDirection(UpiCaptureDirection direction) { this.direction = direction; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getCounterparty() { return counterparty; }
    public void setCounterparty(String counterparty) { this.counterparty = counterparty; }
    public String getSourcePackage() { return sourcePackage; }
    public void setSourcePackage(String sourcePackage) { this.sourcePackage = sourcePackage; }
    public String getReferenceId() { return referenceId; }
    public void setReferenceId(String referenceId) { this.referenceId = referenceId; }
    public Instant getOccurredAt() { return occurredAt; }
    public void setOccurredAt(Instant occurredAt) { this.occurredAt = occurredAt; }
    public UpiCaptureStatus getStatus() { return status; }
    public void setStatus(UpiCaptureStatus status) { this.status = status; }
    public Long getPossibleDuplicateOfCaptureId() { return possibleDuplicateOfCaptureId; }
    public void setPossibleDuplicateOfCaptureId(Long id) { this.possibleDuplicateOfCaptureId = id; }
    public Transaction getLinkedTransaction() { return linkedTransaction; }
    public void setLinkedTransaction(Transaction linkedTransaction) { this.linkedTransaction = linkedTransaction; }
    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
    public Instant getReceivedAt() { return receivedAt; }
}
