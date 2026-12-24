package com.suaoficina.user;

import jakarta.validation.constraints.NotBlank;
import com.suaoficina.shared.MaxUtf8Bytes;
import jakarta.validation.constraints.Size;

public record ChangeMyPasswordRequest(
        @NotBlank(message = "A senha atual é obrigatória") @Size(max = 128) String currentPassword,
        @NotBlank(message = "A nova senha é obrigatória") @Size(min = 10, max = 72, message = "A nova senha deve ter entre 10 e 72 caracteres") @MaxUtf8Bytes(value = 72, message = "A nova senha deve ter no máximo 72 bytes") String newPassword) {
}
