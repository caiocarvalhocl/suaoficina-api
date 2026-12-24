package com.suaoficina.user;

import java.time.LocalDateTime;
import java.math.BigDecimal;
import lombok.Builder;

@Builder
public record UserResponse(
        Long id,
        String name,
        String email,
        Role role,
        Boolean active,
        boolean canReversePayments,
        boolean twoFactorEnabled,
        BigDecimal commissionPercent,
        LocalDateTime createdAt) {

    public static UserResponse fromEntity(User user) {
        return fromEntity(user, true);
    }

    public static UserResponse fromEntity(User user, boolean admin) {
        return UserResponse.builder()
                .id(user.getId()).name(user.getName()).email(user.getEmail())
                .role(user.getRole()).active(user.getActive()).createdAt(user.getCreatedAt())
                .canReversePayments(user.isCanReversePayments()).twoFactorEnabled(user.isTotpEnabled())
                .commissionPercent(admin && user.getRole() == Role.MECANICO ? user.getCommissionPercent() : null)
                .build();
    }
}
