package com.suaoficina.mail;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class ConsoleEmailSenderTest {
    @Test
    void logsFullTextForDevelopment(CapturedOutput output) {
        new ConsoleEmailSender().send("to@test.com", "subject", "line one\nline two", "<p>html</p>");
        assertThat(output.getAll()).contains("to@test.com", "subject", "line one", "line two");
    }
}
