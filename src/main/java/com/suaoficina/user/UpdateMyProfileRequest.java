package com.suaoficina.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Locale;

public record UpdateMyProfileRequest(
        @NotBlank(message = "Nome é obrigatório") @Size(max = 100, message = "Nome deve ter no máximo 100 caracteres") String name,
        @NotBlank(message = "E-mail é obrigatório") @Email(message = "E-mail inválido") @Size(max = 150, message = "E-mail deve ter no máximo 150 caracteres") String email,
        @Size(max = 128) String currentPassword) {

    public UpdateMyProfileRequest {
        email = email == null ? null : email.toLowerCase(Locale.ROOT).trim();
        name = name == null ? null : name.trim();
    }
}
