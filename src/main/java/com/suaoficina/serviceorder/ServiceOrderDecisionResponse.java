package com.suaoficina.serviceorder;

import lombok.Builder;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Builder
public record ServiceOrderDecisionResponse(
        Long id,
        Long serviceOrderId,
        ServiceOrderDecisionType decision,
        DecisionChannel channel,
        DecisionScope scope,
        LocalDateTime decidedAt,
        Long decidedByUserId,
        String decidedByUserName,
        BigDecimal totalAmount,
        String reason) {

    public static ServiceOrderDecisionResponse fromEntity(ServiceOrderDecision decision) {
        return ServiceOrderDecisionResponse.builder()
                .id(decision.getId())
                .serviceOrderId(decision.getServiceOrder().getId())
                .decision(decision.getDecision())
                .channel(decision.getChannel())
                .scope(decision.getScope())
                .decidedAt(decision.getDecidedAt())
                .decidedByUserId(decision.getDecidedBy() == null ? null : decision.getDecidedBy().getId())
                .decidedByUserName(decision.getDecidedBy() == null ? "Cliente via link" : decision.getDecidedBy().getName())
                .totalAmount(decision.getTotalAmount())
                .reason(decision.getReason())
                .build();
    }
}
