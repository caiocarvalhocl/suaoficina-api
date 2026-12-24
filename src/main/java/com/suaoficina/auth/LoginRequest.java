package com.suaoficina.auth;

import java.util.Locale;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder(toBuilder = true)
public record LoginRequest(
        @NotBlank(message = "E-mail é obrigatório") @Email(message = "E-mail inválido") @Size(max = 150, message = "E-mail deve ter no máximo 150 caracteres") String email,
        @NotBlank(message = "Senha é obrigatória") @Size(max = 128) String password) {

    public LoginRequest {
        email = email == null ? null : email.toLowerCase(Locale.ROOT).trim();
    }
}
