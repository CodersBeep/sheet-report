package com.sheetreport.mail;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The account emails. Sent in the background so a slow mail server never slows (or reveals anything about) a request. */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    private final EmailSender sender;
    private final String publicUrl;
    private final ExecutorService executor;

    public MailService(EmailSender sender,
                       @Value("${app.public-url:http://localhost:4200}") String publicUrl,
                       @Value("${app.mail.async:true}") boolean async) {
        this.sender = sender;
        this.publicUrl = publicUrl.replaceAll("/+$", "");
        this.executor = async ? Executors.newFixedThreadPool(2, r -> { Thread t = new Thread(r, "mail"); t.setDaemon(true); return t; }) : null;
    }

    public void sendVerification(String to, String name, String token) {
        String link = publicUrl + "/verify-email?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        send(to, "Verify your email for SheetReport",
                "Hi " + name + ",\n\nConfirm your email address to start creating reports:\n\n" + link
                        + "\n\nThis link works once and expires in 24 hours. If you didn't create a SheetReport account, you can ignore this email.\n\nSheetReport");
    }

    public void sendPasswordReset(String to, String name, String token) {
        String link = publicUrl + "/reset-password?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        send(to, "Reset your SheetReport password",
                "Hi " + name + ",\n\nWe received a request to reset your password. Choose a new one here:\n\n" + link
                        + "\n\nThis link works once and expires in 1 hour. If you didn't ask for this, ignore this email. Your password won't change.\n\nSheetReport");
    }

    public void sendPasswordChanged(String to, String name) {
        send(to, "Your SheetReport password was changed",
                "Hi " + name + ",\n\nYour password was just changed, and you've been signed out everywhere. "
                        + "If this was you, there's nothing to do. If it wasn't, reset your password right away at "
                        + publicUrl + "/forgot-password.\n\nSheetReport");
    }

    private void send(String to, String subject, String body) {
        Runnable job = () -> {
            try { sender.send(to, subject, body); }
            catch (RuntimeException e) { log.warn("Could not send \"{}\" email: {}", subject, e.getClass().getSimpleName()); }
        };
        if (executor == null) job.run(); else executor.submit(job);
    }

    @PreDestroy
    void shutdown() { if (executor != null) executor.shutdown(); }
}
