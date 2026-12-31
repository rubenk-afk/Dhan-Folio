
package com.pennypilot.dto;

import com.pennypilot.entity.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;

public class TransactionResponse {

    private final Long id;
    private final long revision;
    private final TransactionType type;
    private final BigDecimal amount;
    private final BigDecimal nativeAmount;
    private final String nativeCurrency;
    private final BigDecimal ledgerPerNative;
    private final java.time.LocalDate conversionDate;
    private final String description;
    private final Long sourceAccountId;
    private final Long destinationAccountId;
    private final Instant createdAt;
    private final Long categoryId;
    private final Instant occurredAt;
    private final String merchant;
    private final String note;
    private final String paymentSource;


    public TransactionResponse(
            Long id, long revision,
            TransactionType type,
            BigDecimal amount, BigDecimal nativeAmount, String nativeCurrency,
            BigDecimal ledgerPerNative, java.time.LocalDate conversionDate,
            String description,
            Long sourceAccountId,
            Long destinationAccountId,
            Instant createdAt,
            Long categoryId, Instant occurredAt, String merchant, String note, String paymentSource) {

        this.id = id;
        this.revision = revision;
        this.type = type;
        this.amount = amount;
        this.nativeAmount=nativeAmount;
        this.nativeCurrency=nativeCurrency;
        this.ledgerPerNative=ledgerPerNative;
        this.conversionDate=conversionDate;
        this.description = description;
        this.sourceAccountId = sourceAccountId;
        this.destinationAccountId = destinationAccountId;
        this.createdAt = createdAt;
        this.categoryId = categoryId;
        this.occurredAt = occurredAt;
        this.merchant = merchant;
        this.note = note;
        this.paymentSource = paymentSource;
    }

    public String getExactAmount() { return amount.toPlainString(); }
    public String getExactNativeAmount(){return nativeAmount==null?null:nativeAmount.toPlainString();}
    public BigDecimal getNativeAmount(){return nativeAmount;}
    public String getNativeCurrency(){return nativeCurrency;}
    public BigDecimal getLedgerPerNative(){return ledgerPerNative;}
    public String getExactLedgerPerNative(){return ledgerPerNative==null?null:ledgerPerNative.toPlainString();}
    public java.time.LocalDate getConversionDate(){return conversionDate;}

    public long getRevision() { return revision; }
    public Long getId() {
        return id;
    }

    public TransactionType getType() {
        return type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getDescription() {
        return description;
    }

    public Long getSourceAccountId() {
        return sourceAccountId;
    }

    public Long getDestinationAccountId() {
        return destinationAccountId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
    public Instant getOccurredAt() { return occurredAt; }
    public String getMerchant() { return merchant; }
    public String getNote() { return note; }
    public String getPaymentSource() { return paymentSource; }
    public Long getCategoryId() {
        return categoryId;
    }
}
