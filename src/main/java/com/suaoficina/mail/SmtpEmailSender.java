package com.suaoficina.mail;

import io.micrometer.core.instrument.MeterRegistry;
import jakarta.mail.MessagingException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.mail.mode", havingValue = "smtp")
public class SmtpEmailSender implements EmailSender {
    private final JavaMailSender sender;
    private final String from;
    private final MeterRegistry registry;

    public SmtpEmailSender(ObjectProvider<JavaMailSender> sender, @Value("${spring.mail.host:}") String host,
                           @Value("${app.mail.from:}") String from, MeterRegistry registry) {
        if (host.isBlank() || from.isBlank()) {
            throw new IllegalStateException("Modo SMTP exige MAIL_HOST e MAIL_FROM");
        }
        this.sender = sender.getObject();
        this.from = from;
        this.registry = registry;
    }

    @Override
    public void send(String to, String subject, String textBody, String htmlBody) {
        if (to == null || to.contains("\r") || to.contains("\n")) {
            throw new MailPreparationException("Endereço de e-mail inválido.");
        }
        try {
            var message = sender.createMimeMessage();
            var helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(textBody, htmlBody);
            sender.send(message);
            registry.counter("suaoficina.mail.sent", "result", "success").increment();
        } catch (MessagingException ex) {
            registry.counter("suaoficina.mail.sent", "result", "failure").increment();
            throw new MailPreparationException("Falha na preparação de e-mail");
        } catch (RuntimeException ex) {
            registry.counter("suaoficina.mail.sent", "result", "failure").increment();
            throw ex;
        }
    }
}
