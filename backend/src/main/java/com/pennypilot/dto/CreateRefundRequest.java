
package com.pennypilot.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public class CreateRefundRequest {

    @NotNull(message = "Refund amount is required")
    @DecimalMin(
            value = "0.01",
            message = "Refund amount must be greater than zero"
    )
    @Digits(integer = 17, fraction = 2)
    private BigDecimal amount;

    @DecimalMin("0.01")
    @Digits(integer = 17, fraction = 2)
    private BigDecimal nativeAmount;
    public BigDecimal getNativeAmount() { return nativeAmount; }
    public void setNativeAmount(BigDecimal value) { nativeAmount = value; }

    @Size(max = 255)
    private String reason;

    private java.util.UUID clientRequestId;
    public java.util.UUID getClientRequestId() { return clientRequestId; }
    public void setClientRequestId(java.util.UUID value) { clientRequestId = value; }

    public CreateRefundRequest() {
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
