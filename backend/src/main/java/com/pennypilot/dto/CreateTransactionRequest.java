
package com.pennypilot.dto;

import com.pennypilot.entity.TransactionType;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public class CreateTransactionRequest {

    @NotNull
    private TransactionType type;

    @NotNull
    @DecimalMin(value = "0.00", inclusive = false)
    @Digits(integer = 17, fraction = 2)
    private BigDecimal amount;

    // Optional, explicit snapshot for an online manual foreign-currency income or expense.
    private BigDecimal nativeAmount;
    private BigDecimal ledgerPerNative;
    private java.time.LocalDate conversionDate;
    public BigDecimal getNativeAmount(){return nativeAmount;}
    public void setNativeAmount(BigDecimal value){nativeAmount=value;}
    public BigDecimal getLedgerPerNative(){return ledgerPerNative;}
    public void setLedgerPerNative(BigDecimal value){ledgerPerNative=value;}
    public java.time.LocalDate getConversionDate(){return conversionDate;}
    public void setConversionDate(java.time.LocalDate value){conversionDate=value;}

    @Size(max = 255)
    private String description;

    private Long sourceAccountId;

    private Long destinationAccountId;


    @Positive(message = "Category ID must be positive")
    private Long categoryId;


    private java.util.UUID clientRequestId;
    public java.util.UUID getClientRequestId() { return clientRequestId; }
    public void setClientRequestId(java.util.UUID value) { clientRequestId = value; }

    private java.time.Instant occurredAt;
    @Size(max = 120)
    private String merchant;
    @Size(max = 500)
    private String note;

    public java.time.Instant getOccurredAt() { return occurredAt; }
    public void setOccurredAt(java.time.Instant value) { occurredAt = value; }
    public String getMerchant() { return merchant; }
    public void setMerchant(String value) { merchant = value; }
    public String getNote() { return note; }
    public void setNote(String value) { note = value; }

    public CreateTransactionRequest() {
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

    public Long getSourceAccountId() {
        return sourceAccountId;
    }

    public void setSourceAccountId(Long sourceAccountId) {
        this.sourceAccountId = sourceAccountId;
    }

    public Long getDestinationAccountId() {
        return destinationAccountId;
    }

    public void setDestinationAccountId(Long destinationAccountId) {
        this.destinationAccountId = destinationAccountId;
    }


    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

}
