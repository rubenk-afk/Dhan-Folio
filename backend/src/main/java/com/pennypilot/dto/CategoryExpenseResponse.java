
package com.pennypilot.dto;

import java.math.BigDecimal;

public class CategoryExpenseResponse {

    private final Long categoryId;
    private final String categoryName;
    private final BigDecimal totalSpent;

    public CategoryExpenseResponse(
            Long categoryId,
            String categoryName,
            BigDecimal totalSpent) {

        this.categoryId = categoryId;
        this.categoryName = categoryName;
        this.totalSpent = totalSpent;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public BigDecimal getTotalSpent() {
        return totalSpent;
    }
}
