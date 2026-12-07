package com.disasterintelligence.core.auth;

import com.disasterintelligence.core.user.UserAccount;
import com.disasterintelligence.core.user.UserRepository;
import com.disasterintelligence.core.user.UserRole;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokens;

    public AuthService(
            UserRepository users,
            PasswordEncoder passwordEncoder,
            JwtTokenService tokens
    ) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
    }

    @Transactional
    public AuthResponse register(AuthRequest request) {
        validateBcryptPasswordLength(request.password());
        String email = normalizeEmail(request.email());
        if (users.existsByEmail(email)) {
            throw new EmailAlreadyRegisteredException();
        }

        UserAccount user = new UserAccount(
                email,
                passwordEncoder.encode(request.password()),
                UserRole.CITIZEN
        );
        AuthResponse response = tokens.issueFor(user);
        users.save(user);
        return response;
    }

    @Transactional
    public AuthResponse login(AuthRequest request) {
        validateBcryptPasswordLength(request.password());
        UserAccount user = users.findByEmail(normalizeEmail(request.email()))
                .filter(UserAccount::isEnabled)
                .orElseThrow(InvalidCredentialsException::new);
        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new InvalidCredentialsException();
        }

        AuthResponse response = tokens.issueFor(user);
        users.save(user);
        return response;
    }

    @Transactional
    public AuthResponse refresh(String refreshToken) {
        String email = normalizeEmail(tokens.refreshSubject(refreshToken));
        UserAccount user = users.findByEmail(email)
                .filter(UserAccount::isEnabled)
                .orElseThrow(InvalidRefreshTokenException::new);
        if (!tokens.matchesRefreshToken(user, refreshToken)) {
            throw new InvalidRefreshTokenException();
        }

        AuthResponse response = tokens.issueFor(user);
        users.save(user);
        return response;
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private void validateBcryptPasswordLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new InvalidPasswordException();
        }
    }
}
