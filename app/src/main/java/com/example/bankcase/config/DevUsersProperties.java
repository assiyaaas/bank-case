package com.example.bankcase.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;

@Validated
@ConfigurationProperties(prefix = "app.dev-users")
public record DevUsersProperties(@Valid List<Account> accounts) {

    public DevUsersProperties {
        accounts = accounts == null ? List.of() : List.copyOf(accounts);
    }

    public record Account(
            @NotBlank String username,
            @NotBlank
            @Pattern(regexp = "^\\{bcrypt}\\$2[aby]\\$\\d{2}\\$.{53}$", message = "must be a {bcrypt} hash")
            String passwordHash,
            @NotBlank String role) {
    }
}
