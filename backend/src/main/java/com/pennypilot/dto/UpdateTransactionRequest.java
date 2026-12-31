
package com.pennypilot.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class UpdateTransactionRequest {

    @NotBlank(message = "Description is required")
    @Size(
            max = 255,
            message = "Description cannot exceed 255 characters"
    )
    private String description;
    @jakarta.validation.constraints.NotNull(message = "Refresh the transaction before editing")
    private Long expectedRevision;
    public Long getExpectedRevision() { return expectedRevision; }
    public void setExpectedRevision(Long value) { expectedRevision=value; }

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

    public UpdateTransactionRequest() {
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
