package com.suaoficina.mail;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@ConditionalOnProperty(name = "app.mail.mode", havingValue = "console", matchIfMissing = true)
public class ConsoleEmailSender implements EmailSender {
    @Override
    public void send(String to, String subject, String textBody, String htmlBody) {
        if (to == null || to.contains("\r") || to.contains("\n")) {
            throw new IllegalArgumentException("Endereço de e-mail inválido.");
        }
        log.info("E-mail simulado para {} | Assunto: {} | Corpo:\n{}", to, subject,
                textBody.replaceAll("(/orcamento/)[A-Za-z0-9_-]{43}", "$1[oculto]"));
    }
}
