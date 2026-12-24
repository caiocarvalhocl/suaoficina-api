package com.suaoficina.audit;

import com.suaoficina.user.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class AuditLogger {
    public enum PasswordOrigin {
        SELF, RESET, ADMIN
    }

    private static final Logger LOGGER = LoggerFactory.getLogger("AUDIT");

    private final AuditEventWriter writer;
    private final Clock clock;

    public Long actor() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof User user ? user.getId() : null;
    }

    public void event(String event, Long actor, Object... fields) {
        StringBuilder line = new StringBuilder("event=").append(sanitize(event))
                .append(" actor=").append(actor == null ? "anonymous" : actor);
        StringBuilder details = new StringBuilder();
        for (int i = 0; i < fields.length; i += 2) {
            Object value = fields[i + 1];
            if (value instanceof Number || value instanceof Enum<?> || value instanceof Boolean) {
                details.append(' ').append(sanitize(fields[i].toString())).append('=').append(sanitize(value.toString()));
            }
        }
        line.append(details);
        emit(line.toString(), sanitize(event), actor, null, details.toString().trim());
    }

    public void loginIp(String event, String ip) {
        loginIp(event, null, ip);
    }

    public void loginIp(String event, Long actor, String ip) {
        String address = "unknown";
        if (ip != null && (isIpv4(ip) || isIpv6(ip))) {
            try {
                address = InetAddress.getByName(ip).getHostAddress();
            } catch (UnknownHostException ex) {
                address = "unknown";
            }
        }
        emit("event=" + sanitize(event) + " actor=" + (actor == null ? "anonymous" : actor)
                        + " ip=" + sanitize(address), sanitize(event), actor, sanitize(address), "");
    }

    private boolean isIpv4(String ip) {
        return ip.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}")
                && Arrays.stream(ip.split("\\.")).allMatch(part -> Integer.parseInt(part) <= 255);
    }

    private boolean isIpv6(String ip) {
        return ip.contains(":") && ip.matches("[0-9a-fA-F:.]{2,45}");
    }

    private void emit(String line, String event, Long actor, String ip, String details) {
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    persist(line, event, actor, ip, details);
                }
            });
        } else {
            persist(line, event, actor, ip, details);
        }
    }

    private void persist(String line, String event, Long actor, String ip, String details) {
        LOGGER.info("{}", line);
        try {
            writer.save(AuditEvent.builder().occurredAt(LocalDateTime.now(clock)).event(event)
                    .actorId(actor).ip(ip).details(details.length() > 500 ? details.substring(0, 500) : details).build());
        } catch (RuntimeException ex) {
            LOGGER.error("Falha ao gravar evento de auditoria");
        }
    }

    private String sanitize(String value) {
        return value.replaceAll("(?U)[\\s\\p{Cntrl}]", "_");
    }
}
