package com.sheetreport.mail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

@Configuration
public class MailConfig {

    private static final Logger log = LoggerFactory.getLogger(MailConfig.class);

    @Bean
    EmailSender emailSender(ObjectProvider<JavaMailSender> smtp,
                            @Value("${app.mail.from:SheetReport <no-reply@localhost>}") String from,
                            @Value("${app.mail.log-bodies:false}") boolean logBodies) {
        JavaMailSender sender = smtp.getIfAvailable();
        if (sender != null) {
            return new EmailSender() {
                @Override
                public void send(String to, String subject, String body) {
                    SimpleMailMessage m = new SimpleMailMessage();
                    m.setFrom(from);
                    m.setTo(to);
                    m.setSubject(subject);
                    m.setText(body);
                    sender.send(m);
                }

                @Override
                public void send(String to, String replyTo, String subject, String body, Attachment attachment) {
                    try {
                        jakarta.mail.internet.MimeMessage m = sender.createMimeMessage();
                        MimeMessageHelper h = new MimeMessageHelper(m, true, "UTF-8");
                        h.setFrom(from);
                        h.setTo(to);
                        if (replyTo != null && !replyTo.isBlank()) h.setReplyTo(replyTo);
                        h.setSubject(subject);
                        h.setText(body);
                        h.addAttachment(attachment.fileName(), new ByteArrayResource(attachment.content()), attachment.contentType());
                        sender.send(m);
                    } catch (jakarta.mail.MessagingException e) {
                        throw new IllegalStateException("Could not build the email", e);
                    }
                }
            };
        }
        log.warn("Email is not configured (set SPRING_MAIL_HOST and related settings): emails are NOT delivered. "
                + "Verification and password-reset links will not reach users.");
        return new EmailSender() {
            @Override
            public void send(String to, String subject, String body) {
                // Bodies contain live links, so they are only written to the log when explicitly enabled (development).
                if (logBodies) log.info("[dev email] to={} subject={}\n{}", to, subject, body);
                else log.warn("Email not sent (no mail server configured): subject={}", subject);
            }

            @Override
            public void send(String to, String replyTo, String subject, String body, Attachment attachment) {
                if (logBodies) {
                    log.info("[dev email] to={} replyTo={} subject={} attachment={} ({} bytes)\n{}",
                            to, replyTo, subject, attachment.fileName(), attachment.content().length, body);
                } else {
                    log.warn("Email not sent (no mail server configured): subject={}", subject);
                }
            }
        };
    }
}
