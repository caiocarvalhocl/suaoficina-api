package com.suaoficina.auth;

import com.suaoficina.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class TwoFactorController {
    private final TwoFactorService service;

    @PostMapping("/auth/2fa/setup")
    public TwoFactorService.SetupResponse setup(@AuthenticationPrincipal User user) {
        return service.setup(user.getId());
    }

    @PostMapping("/auth/2fa/enable")
    public TwoFactorService.RecoveryResponse enable(@AuthenticationPrincipal User user,
            @RequestBody CodeRequest request) {
        return service.enable(user.getId(), request.code());
    }

    @PostMapping("/auth/2fa/disable")
    public ResponseEntity<Void> disable(@AuthenticationPrincipal User user,
            @Valid @RequestBody DisableRequest request) {
        service.disable(user.getId(), request.password(), request.code());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/users/{id}/2fa/reset")
    public ResponseEntity<Void> reset(@AuthenticationPrincipal User user, @PathVariable Long id) {
        service.reset(user.getId(), id);
        return ResponseEntity.noContent().build();
    }

    public record CodeRequest(String code) {
    }

    public record DisableRequest(
            @NotBlank(message = "Informe a senha atual") @Size(max = 72, message = "Senha atual inválida") String password,
            String code) {
    }
}
