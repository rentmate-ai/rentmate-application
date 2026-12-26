package com.rentmate.auth;

import com.rentmate.user.UserRole;
import java.util.Set;

public record AuthenticatedUser(String userId, String email, Set<UserRole> roles) {

    public boolean isAdmin() {
        return roles != null && roles.contains(UserRole.ADMIN);
    }
}
