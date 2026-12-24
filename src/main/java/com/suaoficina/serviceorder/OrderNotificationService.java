package com.suaoficina.serviceorder;

import com.suaoficina.mail.EmailSender;
import com.suaoficina.payment.PaymentRepository;
import com.suaoficina.payment.PaymentSummary;
import com.suaoficina.workshop.WorkshopService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import com.suaoficina.audit.AuditLogger;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ResourceNotFoundException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import jakarta.mail.MessagingException;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Base64;
import com.suaoficina.auth.TotpEncryption;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderNotificationService {
    private final EmailSender emailSender;
    private final ServiceOrderNotificationRepository notifications;
    private final ServiceOrderRepository orders;
    private final WorkshopService workshop;
    private final PaymentRepository payments;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final QuoteLinkRepository links;
    private final AuditLogger audit;
    private final TotpEncryption encryption;

    public String workshopName() {
        return Objects.requireNonNullElse(workshop.find().name(), "Oficina");
    }

    public String recipient(ServiceOrder order) {
        String email = order.getClient().getEmail();
        return Boolean.TRUE.equals(order.getClient().getEmailNotifications()) && email != null && !email.isBlank()
                ? email : null;
    }

    public void completed(ServiceOrder order) {
        String recipient = recipient(order);
        if (recipient == null) {
            notifications.save(ServiceOrderNotification.builder().serviceOrder(order)
                    .type(ServiceOrderNotification.Type.ORDER_COMPLETED)
                    .status(ServiceOrderNotification.Status.SKIPPED).createdAt(LocalDateTime.now(clock)).build());
            return;
        }
        events.publishEvent(new CompletionMessage(completionMessage(order)));
    }

    private Message completionMessage(ServiceOrder order) {
        var summary = PaymentSummary.of(order, payments.sumActiveAmountByServiceOrderId(order.getId()));
        String body = "Sua moto/veículo está pronto!\nOS #" + order.getId()
                + "\nVeículo: " + order.getVehicle().getBrand() + " " + order.getVehicle().getModel()
                + "\nPlaca: " + order.getVehicle().getLicensePlate()
                + "\nOficina: " + workshopName()
                + "\nTotal: R$ " + order.getTotalAmount()
                + (summary.remainingAmount().signum() > 0 ? "\nSaldo a pagar: R$ " + summary.remainingAmount() : "");
        return new Message(order.getId(), recipient(order),
                "Sua moto/veículo está pronto", body, ServiceOrderNotification.Type.ORDER_COMPLETED);
    }

    @Async("orderNotificationExecutor")
    @TransactionalEventListener
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void afterCompletion(CompletionMessage event) {
        send(event.message());
    }

    @Transactional
    public boolean send(Message message) {
        ServiceOrder order = orders.findById(message.orderId())
                .orElseThrow(() -> new ResourceNotFoundException("Ordem de servico", message.orderId()));
        ServiceOrderNotification notification = ServiceOrderNotification.builder()
                .serviceOrder(order).type(message.type()).createdAt(LocalDateTime.now(clock)).build();
        deliver(notification, message);
        notifications.save(notification);
        return notification.getStatus() == ServiceOrderNotification.Status.SENT;
    }

    @Transactional
    public void resend(Long orderId) {
        ServiceOrder order = orders.findByIdWithLock(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Ordem de servico", orderId));
        var latest = notifications.findFirstByServiceOrderIdAndTypeOrderByIdDesc(
                orderId, ServiceOrderNotification.Type.ORDER_COMPLETED)
                .filter(n -> n.getStatus() == ServiceOrderNotification.Status.FAILED && n.getNextAttemptAt() == null)
                .orElseThrow(() -> new BusinessException("Nenhum aviso de conclusao com falha definitiva"));
        var notification = notifications.save(ServiceOrderNotification.builder().serviceOrder(order)
                .type(latest.getType()).status(ServiceOrderNotification.Status.FAILED)
                .createdAt(LocalDateTime.now(clock)).nextAttemptAt(LocalDateTime.now(clock)).build());
        audit.event("ORDER_NOTIFICATION_RESEND", audit.actor(), "orderId", orderId, "notificationId", notification.getId());
        events.publishEvent(new RetryRequested(notification.getId()));
    }

    @Async("orderNotificationExecutor")
    @TransactionalEventListener
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public void afterResend(RetryRequested event) {
        retry(event.id());
    }

    @Async("orderNotificationExecutor")
    @Transactional
    public void retry(Long id) {
        var notification = notifications.lockById(id).orElse(null);
        if (notification == null || notification.getStatus() != ServiceOrderNotification.Status.FAILED
                || notification.getNextAttemptAt() == null
                || notification.getNextAttemptAt().isAfter(LocalDateTime.now(clock))) {
            return;
        }
        ServiceOrder order = notification.getServiceOrder();
        Message message;
        if (notification.getType() == ServiceOrderNotification.Type.ORDER_COMPLETED) {
            if (order.getStatus() != ServiceOrderStatus.COMPLETED) {
                notification.setStatus(ServiceOrderNotification.Status.SKIPPED);
                notification.setNextAttemptAt(null);
                notification.setLastError(null);
                return;
            }
            message = completionMessage(order);
        } else {
            try {
                String body = new String(Base64.getDecoder().decode(encryption.decrypt(notification.getRetryBody())),
                        StandardCharsets.UTF_8);
                message = new Message(order.getId(), recipient(order), notification.getRetrySubject(),
                        body, notification.getType());
            } catch (RuntimeException ex) {
                notification.setStatus(ServiceOrderNotification.Status.FAILED);
                notification.setNextAttemptAt(null);
                notification.setLastError("PAYLOAD_UNAVAILABLE");
                notification.setRetryBody(null);
                notification.setRetrySubject(null);
                return;
            }
        }
        deliver(notification, message);
        audit.event("ORDER_NOTIFICATION_RETRY", null, "orderId", order.getId(), "notificationId", id,
                "attempts", notification.getAttempts(), "status", notification.getStatus());
    }

    private void deliver(ServiceOrderNotification notification, Message message) {
        notification.setNextAttemptAt(null);
        notification.setLastError(null);
        notification.setRetryBody(null);
        notification.setRetrySubject(null);
        String recipient = recipient(notification.getServiceOrder());
        if (recipient == null || (message.type() == ServiceOrderNotification.Type.QUOTE_SENT && !validQuote(message))) {
            notification.setStatus(ServiceOrderNotification.Status.SKIPPED);
            return;
        }
        notification.setAttempts(notification.getAttempts() + 1);
        try {
            String html = "<pre>" + org.springframework.web.util.HtmlUtils.htmlEscape(message.body()) + "</pre>";
            if (message.type() == ServiceOrderNotification.Type.QUOTE_SENT) {
                String url = message.body().substring(message.body().lastIndexOf(": ") + 2);
                String escapedUrl = org.springframework.web.util.HtmlUtils.htmlEscape(url);
                html = html.replace(escapedUrl, "<a href=\"" + escapedUrl + "\">" + escapedUrl + "</a>");
            }
            emailSender.send(recipient, message.subject(), message.body(), html);
            notification.setStatus(ServiceOrderNotification.Status.SENT);
            notification.setSentAt(LocalDateTime.now(clock));
        } catch (RuntimeException ex) {
            notification.setStatus(ServiceOrderNotification.Status.FAILED);
            notification.setLastError("DELIVERY_FAILED");
            if (isTemporary(ex) && notification.getAttempts() <= 3) {
                notification.setNextAttemptAt(LocalDateTime.now(clock).plusMinutes(switch (notification.getAttempts()) {
                    case 1 -> 5;
                    case 2 -> 30;
                    default -> 120;
                }));
                if (message.type() == ServiceOrderNotification.Type.QUOTE_SENT) {
                    notification.setRetryBody(encryption.encrypt(Base64.getEncoder()
                            .encodeToString(message.body().getBytes(StandardCharsets.UTF_8))));
                    notification.setRetrySubject(message.subject());
                }
            }
            log.warn("Falha ao enviar aviso de ordem de servico");
        }
    }

    private boolean isTemporary(Throwable failure) {
        if (failure instanceof MailPreparationException || failure instanceof MailParseException
                || failure instanceof MailAuthenticationException || failure instanceof IllegalArgumentException) {
            return false;
        }
        if (failure instanceof SMTPAddressFailedException addressFailure && addressFailure.getReturnCode() >= 500
                || failure instanceof SMTPSendFailedException sendFailure && sendFailure.getReturnCode() >= 500) {
            return false;
        }
        if (failure instanceof MailSendException sendFailure) {
            for (Exception cause : sendFailure.getMessageExceptions()) {
                if (!isTemporary(cause)) {
                    return false;
                }
            }
        }
        if (failure instanceof MessagingException messaging && messaging.getNextException() != null
                && messaging.getNextException() != failure.getCause() && !isTemporary(messaging.getNextException())) {
            return false;
        }
        return failure.getCause() == null || isTemporary(failure.getCause());
    }

    private boolean validQuote(Message message) {
        if (message.body() == null) {
            return false;
        }
        String token = message.body().substring(message.body().lastIndexOf('/') + 1);
        try {
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
            return links.findByTokenHash(hash).filter(link -> link.getServiceOrder().getId().equals(message.orderId()) && link.getRevokedAt() == null
                    && link.getDecidedAt() == null && link.getExpiresAt().isAfter(LocalDateTime.now(clock))).isPresent();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public record RetryRequested(Long id) {
    }

    public record Message(Long orderId, String recipient, String subject, String body,
                          ServiceOrderNotification.Type type) {
    }

    public record CompletionMessage(Message message) {
    }
}
