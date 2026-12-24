package com.suaoficina.serviceorder;

import com.suaoficina.audit.AuditLogger;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.InsufficientStockException;
import com.suaoficina.exception.ConflictException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.user.User;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

@Service
@RequiredArgsConstructor
public class QuoteLinkService {
    private final QuoteLinkRepository links;
    private final ServiceOrderRepository orders;
    private final ServiceOrderService orderService;
    private final QuoteLinkRevocation revocation;
    private final OrderNotificationService notifications;
    private final AuditLogger audit;
    private final Clock clock;
    private final ObjectMapper mapper;
    private final SecureRandom random = new SecureRandom();

    @Value("${app.quote-link-days:7}")
    private long days;

    @Value("${app.frontend-url}")
    private String frontendUrl;

    @Transactional
    public Created create(Long id, User user) {
        ServiceOrder order = orders.findByIdWithLock(id)
                .orElseThrow(() -> new ResourceNotFoundException("Ordem de serviço", id));
        if ((order.getStatus() != ServiceOrderStatus.QUOTE && !order.canDecideAddendum()) || order.getItems().isEmpty()
                || order.getTotalAmount().signum() <= 0) {
            throw new BusinessException("A OS deve estar em orçamento, com itens e total positivo");
        }
        if (days < 1) {
            throw new IllegalStateException("Validade do link de orçamento deve ser positiva");
        }
        revocation.revoke(id, user.getId());
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime expiresAt = now.plusDays(days);
        PublicQuoteResponse snapshot = PublicQuoteResponse.fromOrder(order, notifications.workshopName(), expiresAt);
        QuoteLink link = links.save(QuoteLink.builder().serviceOrder(order).createdBy(user)
                .tokenHash(hash(token)).createdAt(now).expiresAt(expiresAt).snapshot(serialize(snapshot)).build());
        audit.event("QUOTE_LINK_CREATED", user.getId(), "orderId", id, "linkId", link.getId());
        String url = frontendUrl.replaceAll("/+$", "") + "/orcamento/" + token;
        String subject = snapshot.addendum() ? "Aditivo ao orçamento aprovado da OS #" + id : "Orçamento da OS #" + id;
        String body = subject + "\nOficina: " + snapshot.workshopName() + "\nTotal: R$ " + snapshot.total()
                + "\nConsulte e decida o orçamento: " + url;
        return new Created(url, expiresAt, new OrderNotificationService.Message(id, notifications.recipient(order),
                subject, body, ServiceOrderNotification.Type.QUOTE_SENT));
    }

    @Transactional(readOnly = true)
    public State state(Long id) {
        QuoteLink link = links.findFirstByServiceOrderIdOrderByIdDesc(id)
                .orElseThrow(() -> new ResourceNotFoundException("Link de orçamento não encontrado"));
        String status = link.getDecision() != null ? link.getDecision().name()
                : link.getRevokedAt() != null ? "REVOKED"
                : !link.getExpiresAt().isAfter(LocalDateTime.now(clock)) ? "EXPIRED" : "PENDING";
        return new State(status, link.getExpiresAt(), link.getDecidedAt());
    }

    @Transactional(readOnly = true)
    public PublicQuoteResponse get(String token) {
        return response(validLink(hash(token)));
    }

    @Transactional
    public PublicQuoteResponse decide(String token, ServiceOrderDecisionType decision, String reason) {
        String hash = hash(token);
        Long id = links.findOrderIdByTokenHash(hash).orElseThrow(this::invalidLink);
        ServiceOrder order = orders.findByIdWithLock(id).orElseThrow(this::invalidLink);
        QuoteLink link = validLink(hash);
        if (!link.getExpiresAt().isAfter(LocalDateTime.now(clock))) {
            throw invalidLink();
        }
        if (link.getDecision() != null) {
            if (link.getDecision() != decision) {
                throw new ConflictException("Orçamento já decidido");
            }
            return response(link);
        }
        if (response(link).addendum() ? !order.canDecideAddendum() : order.getStatus() != ServiceOrderStatus.QUOTE) {
            throw invalidLink();
        }
        if (decision == ServiceOrderDecisionType.APPROVED) {
            try {
                orderService.approveDecision(order, null);
            } catch (InsufficientStockException ex) {
                throw new BusinessException("Algum item do orçamento está indisponível no momento. Entre em contato com a oficina.");
            }
        } else {
            try {
                orderService.rejectDecision(order, reason, null);
            } catch (BusinessException ex) {
                throw new BusinessException("Não foi possível recusar o orçamento. Entre em contato com a oficina.");
            }
        }
        link.setDecision(decision);
        link.setDecidedAt(LocalDateTime.now(clock));
        revocation.revoke(id, null);
        audit.event("QUOTE_LINK_" + decision.name(), null, "orderId", id, "linkId", link.getId());
        return response(link);
    }

    private QuoteLink validLink(String hash) {
        QuoteLink link = links.findByTokenHash(hash).orElseThrow(this::invalidLink);
        if (link.getRevokedAt() != null || (link.getDecision() == null
                && !link.getExpiresAt().isAfter(LocalDateTime.now(clock)))) {
            throw invalidLink();
        }
        return link;
    }

    private ResourceNotFoundException invalidLink() {
        return new ResourceNotFoundException("Link inválido ou expirado");
    }

    private String hash(String token) {
        if (!token.matches("[A-Za-z0-9_-]{43}")) {
            throw invalidLink();
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 indisponível");
        }
    }

    private String serialize(PublicQuoteResponse snapshot) {
        try {
            return mapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Falha ao preparar orçamento");
        }
    }

    private PublicQuoteResponse response(QuoteLink link) {
        try {
            return mapper.readValue(link.getSnapshot(), PublicQuoteResponse.class).withDecision(link.getDecision());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Falha ao ler orçamento");
        }
    }

    public record Created(String link, LocalDateTime expiresAt, OrderNotificationService.Message message) {
    }

    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)
    public record State(String status, LocalDateTime expiresAt, LocalDateTime decidedAt) {
    }
}
