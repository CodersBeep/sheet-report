package com.sheetreport.mail;

/** Sends one plain-text email. Implementations: SMTP when configured, a logger otherwise. */
public interface EmailSender {
    void send(String to, String subject, String body);
}
