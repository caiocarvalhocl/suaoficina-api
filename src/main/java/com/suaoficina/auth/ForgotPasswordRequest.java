package com.suaoficina.auth;

import jakarta.validation.constraints.Size;

public record ForgotPasswordRequest(@Size(max = 150) String email) {
}
