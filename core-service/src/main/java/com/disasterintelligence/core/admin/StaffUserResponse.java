package com.disasterintelligence.core.admin;

import com.disasterintelligence.core.user.UserRole;

import java.util.UUID;

public record StaffUserResponse(UUID id, String email, UserRole role) {
}
