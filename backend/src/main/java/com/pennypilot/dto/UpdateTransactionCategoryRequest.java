
package com.pennypilot.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public class UpdateTransactionCategoryRequest {

    @NotNull(message = "Refresh the transaction before changing its category")
    private Long expectedRevision;

    @NotNull(message = "Category ID is required")
    @Positive(message = "Category ID must be positive")
    private Long categoryId;

    public UpdateTransactionCategoryRequest() {
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    public Long getExpectedRevision() { return expectedRevision; }
    public void setExpectedRevision(Long value) { expectedRevision=value; }
}
