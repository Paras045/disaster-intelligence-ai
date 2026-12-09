package com.disasterintelligence.core.admin;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('COMMAND_ADMIN')")
public class AdminController {

    private final AdminUserService users;

    public AdminController(AdminUserService users) {
        this.users = users;
    }

    @GetMapping("/ping")
    public Map<String, String> ping() {
        return Map.of("status", "authorized");
    }

    @PostMapping("/users")
    public StaffUserResponse createStaffUser(
            @Valid @RequestBody CreateStaffUserRequest request
    ) {
        return users.createStaffUser(request);
    }
}
