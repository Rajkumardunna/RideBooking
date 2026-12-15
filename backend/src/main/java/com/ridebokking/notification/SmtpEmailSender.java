package com.ridebokking.notification;

import com.ridebokking.user.User;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.util.Properties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Email through any SMTP service (Brevo, Amazon SES, Gmail Workspace, Zoho ...), RB_EMAIL_PROVIDER=SMTP.
 * STARTTLS is required. Host, port, user, password and sender come from RB_SMTP_* environment variables only.
 */
@Component
@ConditionalOnProperty(name = "rb.notify.email", havingValue = "SMTP")
public class SmtpEmailSender implements ChannelSender {

    private final Session session;
    private final String from;
    private final String user;
    private final String password;
    private final String host;
    private final int port;

    public SmtpEmailSender(@Value("${rb.notify.smtp.host:}") String host,
                           @Value("${rb.notify.smtp.port:587}") int port,
                           @Value("${rb.notify.smtp.username:}") String user,
                           @Value("${rb.notify.smtp.password:}") String password,
                           @Value("${rb.notify.smtp.from:}") String from) {
        if (host.isBlank() || from.isBlank()) throw new IllegalStateException("RB_EMAIL_PROVIDER=SMTP needs RB_SMTP_HOST and RB_SMTP_FROM");
        Properties p = new Properties();
        p.put("mail.smtp.host", host);
        p.put("mail.smtp.port", String.valueOf(port));
        p.put("mail.smtp.auth", String.valueOf(!user.isBlank()));
        p.put("mail.smtp.starttls.enable", "true");
        p.put("mail.smtp.starttls.required", "true");
        p.put("mail.smtp.connectiontimeout", "10000");
        p.put("mail.smtp.timeout", "15000");
        this.session = Session.getInstance(p);
        this.from = from;
        this.user = user;
        this.password = password;
        this.host = host;
        this.port = port;
    }

    @Override public String channel() { return "EMAIL"; }

    @Override public String providerName() { return "SMTP"; }

    @Override
    public void send(User to, String title, String body) {
        if (to.getEmail() == null || to.getEmail().isBlank()) throw new IllegalStateException("No email address");
        try {
            MimeMessage m = new MimeMessage(session);
            m.setFrom(new InternetAddress(from));
            m.setRecipient(Message.RecipientType.TO, new InternetAddress(to.getEmail()));
            m.setSubject(title == null ? "RideBooking" : title, "UTF-8");
            m.setText(body == null ? "" : body, "UTF-8");
            try (Transport t = session.getTransport("smtp")) {
                t.connect(host, port, user.isBlank() ? null : user, user.isBlank() ? null : password);
                t.sendMessage(m, m.getAllRecipients());
            }
        } catch (MessagingException e) {
            throw new IllegalStateException("Email not delivered: " + e.getMessage(), e);
        }
    }
}
