
package com.pennypilot.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@org.hibernate.annotations.SQLRestriction("deleted_at IS NULL")
@Table(name = "transactions", uniqueConstraints = @UniqueConstraint(name = "uk_transactions_user_request", columnNames = {"user_id", "client_request_id"}))
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    @Column(nullable = false)
    private long revision;
    public long getRevision() { return revision; }
    @Column(name="deleted_at")
    private Instant deletedAt;
    @Column(name="last_delete_key",length=36)
    private String lastDeleteKey;
    @Column(name="last_restore_key",length=36)
    private String lastRestoreKey;
    @Column(name="last_edit_key",length=36)
    private String lastEditKey;
    @Column(name="last_edit_fingerprint",length=64)
    private String lastEditFingerprint;
    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant value) { deletedAt=value; }
    public String getLastDeleteKey() { return lastDeleteKey; }
    public void setLastDeleteKey(String value) { lastDeleteKey=value; }
    public String getLastRestoreKey() { return lastRestoreKey; }
    public void setLastRestoreKey(String value) { lastRestoreKey=value; }
    public String getLastEditKey() { return lastEditKey; }
    public void setLastEditKey(String value) { lastEditKey=value; }
    public String getLastEditFingerprint() { return lastEditFingerprint; }
    public void setLastEditFingerprint(String value) { lastEditFingerprint=value; }


    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TransactionType type;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name="native_amount",precision=19,scale=2)
    private BigDecimal nativeAmount;
    @Column(name="native_currency",length=3)
    private String nativeCurrency;
    @Column(name="ledger_per_native",precision=24,scale=12)
    private BigDecimal ledgerPerNative;
    @Column(name="conversion_date")
    private java.time.LocalDate conversionDate;
    public BigDecimal getNativeAmount(){return nativeAmount;}
    public void setNativeAmount(BigDecimal value){nativeAmount=value;}
    public String getNativeCurrency(){return nativeCurrency;}
    public void setNativeCurrency(String value){nativeCurrency=value;}
    public BigDecimal getLedgerPerNative(){return ledgerPerNative;}
    public void setLedgerPerNative(BigDecimal value){ledgerPerNative=value;}
    public java.time.LocalDate getConversionDate(){return conversionDate;}
    public void setConversionDate(java.time.LocalDate value){conversionDate=value;}
    public BigDecimal getAccountAmount(){return nativeAmount==null?amount:nativeAmount;}

    @Column(length = 255)
    private String description;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_account_id")
    private Account sourceAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "destination_account_id")
    private Account destinationAccount;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(nullable = false)
    private Instant occurredAt = createdAt;

    @Column(length = 120)
    private String merchant;

    @Column(length = 500)
    private String note;

    @Column(nullable = false, length = 12)
    private String paymentSource = "MANUAL";

    public Instant getOccurredAt() { return occurredAt; }
    public void setOccurredAt(Instant value) { occurredAt = value; }
    public String getMerchant() { return merchant; }
    public void setMerchant(String value) { merchant = value; }
    public String getNote() { return note; }
    public void setNote(String value) { note = value; }
    public String getPaymentSource() { return paymentSource; }
    public void setPaymentSource(String value) { paymentSource = value; }


    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;


    @Column(name = "client_request_id", length = 36, updatable = false)
    private String clientRequestId;
    public String getClientRequestId() { return clientRequestId; }
    public void setClientRequestId(String value) { clientRequestId = value; }

    @Column(name = "request_fingerprint", length = 64, updatable = false)
    private String requestFingerprint;
    public String getRequestFingerprint() { return requestFingerprint; }
    public void setRequestFingerprint(String value) { requestFingerprint = value; }

    public Transaction() {
    }

    public Long getId() {
        return id;
    }

    public TransactionType getType() {
        return type;
    }

    public void setType(TransactionType type) {
        this.type = type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Account getSourceAccount() {
        return sourceAccount;
    }

    public void setSourceAccount(Account sourceAccount) {
        this.sourceAccount = sourceAccount;
    }

    public Account getDestinationAccount() {
        return destinationAccount;
    }

    public void setDestinationAccount(Account destinationAccount) {
        this.destinationAccount = destinationAccount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }


    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
    }

}
