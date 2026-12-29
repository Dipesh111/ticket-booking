package com.ticketbooking.account;

import com.ticketbooking.common.ApiException;
import com.ticketbooking.common.AppProperties;
import com.ticketbooking.testing.Bug;
import com.ticketbooking.testing.TestControls;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AccountService {
    private static final int MAX_FAILED = 5;
    private static final Duration LOCK = Duration.ofMinutes(15);

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JwtEncoder jwt;
    private final AppProperties props;
    private final TestControls controls;

    public record UserView(UUID id, String email, String fullName, String phone, User.Role role) {
        public static UserView of(User u) {
            return new UserView(u.getId(), u.getEmail(), u.getFullName(), u.getPhone(), u.getRole());
        }
    }

    public record Session(String token, Instant expiresAt, UserView user) {}

    @Transactional
    public Session register(String email, String password, String fullName, String phone) {
        int min = controls.on(Bug.SHORT_PASSWORD_ACCEPTED) ? 4 : 8;
        boolean strong = password.length() >= min
                && (min < 8 || password.chars().anyMatch(Character::isDigit) && password.chars().anyMatch(Character::isLetter));
        if (!strong) {
            throw ApiException.bad("WEAK_PASSWORD", "Use 8 or more characters with at least one letter and one number.");
        }
        String address = normalise(email);
        if (users.existsByEmail(address)) {
            throw ApiException.conflict("EMAIL_TAKEN", "An account with this email already exists.");
        }
        User user = users.saveAndFlush(new User(UUID.randomUUID(), address, passwords.encode(password), fullName.trim(),
                phone, User.Role.CUSTOMER, controls.now()));
        return session(user);
    }

    /** The failure counter must be saved even though the call ends in an error. */
    @Transactional(noRollbackFor = ApiException.class)
    public Session login(String email, String password) {
        Instant now = controls.now();
        User user = users.findByEmail(normalise(email)).orElseThrow(this::badLogin);
        if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
            throw new ApiException(HttpStatus.LOCKED, "ACCOUNT_LOCKED", "Too many wrong passwords. Try again in 15 minutes.");
        }
        if (!passwords.matches(password, user.getPasswordHash())) {
            int failed = user.getFailedLogins() + 1;
            user.setFailedLogins(failed);
            if (failed >= MAX_FAILED && !controls.on(Bug.NO_ACCOUNT_LOCK)) {
                user.setFailedLogins(0);
                user.setLockedUntil(now.plus(LOCK));
            }
            throw badLogin();
        }
        user.setFailedLogins(0);
        user.setLockedUntil(null);
        return session(user);
    }

    @Transactional(readOnly = true)
    public UserView me(UUID id) {
        return users.findById(id).map(UserView::of).orElseThrow(() -> ApiException.notFound("Account"));
    }

    private Session session(User user) {
        // Tokens use the real clock: the test clock moves shows and holds, not sign-ins.
        Instant now = Instant.now();
        Instant expires = now.plus(props.tokenTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer("ticket-booking").subject(user.getId().toString())
                .issuedAt(now).expiresAt(expires).claim("role", user.getRole().name()).build();
        String token = jwt.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return new Session(token, expires, UserView.of(user));
    }

    private ApiException badLogin() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "BAD_CREDENTIALS", "The email or password is wrong.");
    }

    private static String normalise(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
