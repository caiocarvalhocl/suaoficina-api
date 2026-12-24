package com.suaoficina.mail;

public interface EmailSender {
    void send(String to, String subject, String textBody, String htmlBody);
}
