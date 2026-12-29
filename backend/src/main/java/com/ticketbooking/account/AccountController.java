package com.ticketbooking.account;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Accounts")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
class AccountController {
    private final AccountService accounts;

    record RegisterRequest(
            @NotBlank(message = "Enter your email.") @Size(max = 160)
            @Email(regexp = "[^@\\s]+@[^@\\s]+\\.[A-Za-z]{2,}", message = "Enter a valid email address.") String email,
            @NotNull(message = "Enter a password.") @Size(max = 72, message = "Use 72 characters or fewer.") String password,
            @NotBlank(message = "Enter your name.") @Size(max = 120, message = "Use 120 characters or fewer.") String fullName,
            @Pattern(regexp = "[6-9]\\d{9}", message = "Enter a 10-digit mobile number.") String phone) {}

    record LoginRequest(@NotBlank(message = "Enter your email.") String email,
                        @NotBlank(message = "Enter your password.") String password) {}

    @SecurityRequirements
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    AccountService.Session register(@Valid @RequestBody RegisterRequest r) {
        return accounts.register(r.email(), r.password(), r.fullName(), r.phone());
    }

    @SecurityRequirements
    @PostMapping("/login")
    AccountService.Session login(@Valid @RequestBody LoginRequest r) {
        return accounts.login(r.email(), r.password());
    }

    @GetMapping("/me")
    AccountService.UserView me(@AuthenticationPrincipal Jwt jwt) {
        return accounts.me(UUID.fromString(jwt.getSubject()));
    }
}
