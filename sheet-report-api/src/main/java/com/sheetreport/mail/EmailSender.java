package com.sheetreport.mail;

/** Sends email. Implementations: SMTP when configured, a logger otherwise. */
public interface EmailSender {
    void send(String to, String subject, String body);

    /** A file attached to an email. */
    record Attachment(String fileName, String contentType, byte[] content) { }

    /**
     * Sends an email with one attachment.
     * @param replyTo where replies go (the report owner), or null
     */
    default void send(String to, String replyTo, String subject, String body, Attachment attachment) {
        send(to, subject, body + "\n\n[attachment: " + attachment.fileName() + "]");
    }
}
