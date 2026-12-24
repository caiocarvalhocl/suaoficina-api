package com.suaoficina.auth;

import com.suaoficina.user.UserResponse;
import lombok.Builder;

@Builder
public record AuthResponse(
        String token,
        String type,
        Long expiresIn,
        UserResponse user,
        boolean mustChangePassword) {
}
