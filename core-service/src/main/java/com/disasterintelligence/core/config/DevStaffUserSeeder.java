package com.disasterintelligence.core.config;

import com.disasterintelligence.core.user.UserAccount;
import com.disasterintelligence.core.user.UserRepository;
import com.disasterintelligence.core.user.UserRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Component
@Profile("dev")
public class DevStaffUserSeeder implements ApplicationRunner {

    private static final Logger LOGGER =
            LoggerFactory.getLogger(DevStaffUserSeeder.class);

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final Environment environment;

    public DevStaffUserSeeder(
            UserRepository users,
            PasswordEncoder passwordEncoder,
            Environment environment
    ) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        seed(
                UserRole.COMMAND_ADMIN,
                "DEV_COMMAND_ADMIN_EMAIL",
                "DEV_COMMAND_ADMIN_PASSWORD",
                "admin.local@example.test",
                "local-admin-change-me-2026"
        );
        seed(
                UserRole.RESCUE_TEAM,
                "DEV_RESCUE_TEAM_EMAIL",
                "DEV_RESCUE_TEAM_PASSWORD",
                "rescue.local@example.test",
                "local-rescue-change-me-2026"
        );
        seed(
                UserRole.SHELTER_MANAGER,
                "DEV_SHELTER_MANAGER_EMAIL",
                "DEV_SHELTER_MANAGER_PASSWORD",
                "shelter.local@example.test",
                "local-shelter-change-me-2026"
        );
    }

    private void seed(
            UserRole role,
            String emailVariable,
            String passwordVariable,
            String defaultEmail,
            String defaultPassword
    ) {
        String email = required(emailVariable, defaultEmail)
                .trim()
                .toLowerCase(Locale.ROOT);
        String password = required(passwordVariable, defaultPassword);
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException(passwordVariable + " exceeds BCrypt's byte limit");
        }
        if (users.existsByEmail(email)) {
            return;
        }
        users.save(new UserAccount(
                email,
                passwordEncoder.encode(password),
                role
        ));
        LOGGER.info("Created dev-only {} account {}", role, email);
    }

    private String required(String variable, String defaultValue) {
        String value = environment.getProperty(variable, defaultValue);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(variable + " must not be blank");
        }
        return value;
    }
}
