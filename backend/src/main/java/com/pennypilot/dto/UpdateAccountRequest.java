
package com.pennypilot.dto;

import com.pennypilot.entity.AccountType;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class UpdateAccountRequest {

    @Size(max = 100)
    @Pattern(
            regexp = ".*\\S.*",
            message = "Account name cannot be blank"
    )
    private String name;

    private AccountType type;

    @Size(max = 120)
    private String provider;

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }

    public UpdateAccountRequest() {
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public AccountType getType() {
        return type;
    }

    public void setType(AccountType type) {
        this.type = type;
    }
}
