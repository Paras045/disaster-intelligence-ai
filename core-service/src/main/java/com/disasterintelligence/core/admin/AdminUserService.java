package com.disasterintelligence.core.admin;

import com.disasterintelligence.core.auth.EmailAlreadyRegisteredException;
import com.disasterintelligence.core.auth.InvalidPasswordException;
import com.disasterintelligence.core.user.UserAccount;
import com.disasterintelligence.core.user.UserRepository;
import com.disasterintelligence.core.user.UserRole;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Service
public class AdminUserService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    public AdminUserService(
            UserRepository users,
            PasswordEncoder passwordEncoder
    ) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public StaffUserResponse createStaffUser(CreateStaffUserRequest request) {
        if (request.role() == UserRole.CITIZEN) {
            throw new InvalidStaffRoleException();
        }
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new InvalidPasswordException();
        }
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmail(email)) {
            throw new EmailAlreadyRegisteredException();
        }
        UserAccount user = users.save(new UserAccount(
                email,
                passwordEncoder.encode(request.password()),
                request.role()
        ));
        return new StaffUserResponse(user.getId(), user.getEmail(), user.getRole());
    }
}
