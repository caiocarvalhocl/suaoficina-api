package com.suaoficina.mail;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import java.util.Properties;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SmtpEmailSenderTest {
    @Test
    void sendsMultipartMessage() throws Exception {
        JavaMailSender mail = mock(JavaMailSender.class);
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(mail);
        MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
        when(mail.createMimeMessage()).thenReturn(message);
        var sender = new SmtpEmailSender(provider, "localhost", "from@test.com", new SimpleMeterRegistry());
        sender.send("to@test.com", "subject", "plain", "<p>html</p>");
        verify(mail).send(message);
        assertThat(message.getSubject()).isEqualTo("subject");
        assertThat(message.getAllRecipients()[0].toString()).isEqualTo("to@test.com");
        assertThat(message.getContent()).isInstanceOf(jakarta.mail.Multipart.class);
    }

    @Test
    void countsSuccessfulAndFailedDeliveries() throws Exception {
        JavaMailSender mail = mock(JavaMailSender.class);
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(mail);
        when(mail.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        var registry = new SimpleMeterRegistry();
        var sender = new SmtpEmailSender(provider, "localhost", "from@test.com", registry);
        sender.send("to@test.com", "subject", "plain", "<p>html</p>");
        doThrow(new org.springframework.mail.MailSendException("down")).when(mail).send(any(MimeMessage.class));
        assertThatThrownBy(() -> sender.send("to@test.com", "subject", "plain", "<p>html</p>"))
                .isInstanceOf(org.springframework.mail.MailSendException.class);
        assertThat(registry.counter("suaoficina.mail.sent", "result", "failure").count()).isEqualTo(1.0);
    }

    @Test
    void incompleteSmtpConfigurationFailsContextStartup() {
        new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withBean(io.micrometer.core.instrument.MeterRegistry.class, SimpleMeterRegistry::new)
                .withUserConfiguration(SmtpEmailSender.class)
                .withPropertyValues("app.mail.mode=smtp", "spring.mail.host=localhost")
                .run(context -> assertThat(context).hasFailed()
                        .getFailure().hasRootCauseMessage("Modo SMTP exige MAIL_HOST e MAIL_FROM"));
    }

    @Test
    void rejectsLineBreaksInRecipient() {
        JavaMailSender mail = mock(JavaMailSender.class);
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(mail);
        var sender = new SmtpEmailSender(provider, "localhost", "from@test.com", new SimpleMeterRegistry());
        for (String address : new String[]{"to@test.com\rBcc: other@test.com", "to@test.com\nBcc: other@test.com"}) {
            assertThatThrownBy(() -> sender.send(address, "subject", "plain", "html"))
                    .isInstanceOf(org.springframework.mail.MailPreparationException.class);
        }
        verifyNoInteractions(mail);
    }

    @Test
    void requiresHostAndFrom() {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        assertThatThrownBy(() -> new SmtpEmailSender(provider, "", "from@test.com", new SimpleMeterRegistry()))
                .hasMessageContaining("MAIL_HOST e MAIL_FROM");
        assertThatThrownBy(() -> new SmtpEmailSender(provider, "localhost", "", new SimpleMeterRegistry()))
                .hasMessageContaining("MAIL_HOST e MAIL_FROM");
        verifyNoInteractions(provider);
    }
}
