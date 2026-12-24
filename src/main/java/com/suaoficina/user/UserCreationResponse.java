package com.suaoficina.user;

public record UserCreationResponse(UserResponse user, boolean emailSent) {
}
