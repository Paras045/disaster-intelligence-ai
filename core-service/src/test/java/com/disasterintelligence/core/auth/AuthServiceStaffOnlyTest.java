package com.disasterintelligence.core.auth;

import com.disasterintelligence.core.user.UserAccount;
import com.disasterintelligence.core.user.UserRepository;
import com.disasterintelligence.core.user.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceStaffOnlyTest {

    @Mock
    private UserRepository users;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtTokenService tokens;

    private AuthService service;

    @BeforeEach
    void setUp() {
        service = new AuthService(users, passwordEncoder, tokens);
    }

    @Test
    void citizenAccountCannotLogInEvenWithValidCredentials() {
        UserAccount citizen = new UserAccount(
                "citizen@example.test",
                "encoded-password",
                UserRole.CITIZEN
        );
        when(users.findByEmail("citizen@example.test"))
                .thenReturn(Optional.of(citizen));
        when(passwordEncoder.matches("long-valid-password", "encoded-password"))
                .thenReturn(true);

        assertThatThrownBy(() -> service.login(new AuthRequest(
                "citizen@example.test",
                "long-valid-password"
        ))).isInstanceOf(InvalidCredentialsException.class);

        verify(tokens, never()).issueFor(citizen);
    }

    @Test
    void citizenRefreshTokenCannotBeRenewed() {
        UserAccount citizen = new UserAccount(
                "citizen@example.test",
                "encoded-password",
                UserRole.CITIZEN
        );
        when(tokens.refreshSubject("citizen-refresh-token"))
                .thenReturn("citizen@example.test");
        when(users.findByEmail("citizen@example.test"))
                .thenReturn(Optional.of(citizen));

        assertThatThrownBy(() -> service.refresh("citizen-refresh-token"))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verify(tokens, never()).issueFor(citizen);
        verify(tokens, never()).matchesRefreshToken(citizen, "citizen-refresh-token");
    }
}
