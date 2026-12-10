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
        String email = environment.getProperty("DEV_ADMIN_EMAIL");
        String password = environment.getProperty("DEV_ADMIN_PASSWORD");

        if (email == null || email.isBlank()) {
            LOGGER.warn("DEV_ADMIN_EMAIL not set; skipping COMMAND_ADMIN seeding");
            return;
        }
        if (password == null || password.isBlank()) {
            LOGGER.warn("DEV_ADMIN_PASSWORD not set; skipping COMMAND_ADMIN seeding");
            return;
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("DEV_ADMIN_PASSWORD exceeds BCrypt's byte limit");
        }
        if (users.existsByEmail(normalizedEmail)) {
            LOGGER.info("Dev-only COMMAND_ADMIN account {} already exists", normalizedEmail);
            return;
        }
        users.save(new UserAccount(
                normalizedEmail,
                passwordEncoder.encode(password),
                UserRole.COMMAND_ADMIN
        ));
        LOGGER.info("Created dev-only COMMAND_ADMIN account {}", normalizedEmail);
    }
}