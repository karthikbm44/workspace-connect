package com.workspaceconnect.auth;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Sends the app's emails. If {@code BREVO_API_KEY} is set, they go through Brevo's HTTPS API (needed on hosts that
 * block outbound SMTP ports, such as Render's free plan). Otherwise they go over SMTP, configured in
 * {@code backend/config/application.yml} or the SPRING_MAIL_* environment variables. If neither is configured,
 * nothing is sent and a warning is logged.
 * Runs on a separate thread so the response time of a request never reveals whether an email was sent.
 */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);
    private static final String BREVO_URL = "https://api.brevo.com/v3/smtp/email";

    private final ObjectProvider<JavaMailSender> sender;
    private final String host;
    private final String from;
    private final String brevoApiKey;
    private final RestClient http;

    public MailService(ObjectProvider<JavaMailSender> sender,
                       @Value("${spring.mail.host:}") String host,
                       @Value("${app.mail.from:${spring.mail.username:}}") String from,
                       @Value("${BREVO_API_KEY:}") String brevoApiKey) {
        this.sender = sender;
        this.host = host;
        this.from = from;
        this.brevoApiKey = brevoApiKey;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        factory.setReadTimeout(Duration.ofSeconds(20));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    @Async
    public void sendPasswordReset(String to, String fullName, String link, long validMinutes) {
        String body = "Hello " + fullName + ",\n\n"
                + "We received a request to reset your WorkSpace Connect password.\n"
                + "Open this link to choose a new password (it works once and expires in " + validMinutes
                + " minutes):\n\n" + link + "\n\n"
                + "If you did not ask for this, you can ignore this email. Your password stays the same.\n\n"
                + "WorkSpace Connect";
        send(to, "Reset your WorkSpace Connect password", body);
    }

    /** Sends a one-time 6-digit OTP to verify a password change request. */
    @Async
    public void sendPasswordChangeOtp(String to, String fullName, String otp, long validMinutes) {
        String body = "Hello " + fullName + ",\n\n"
                + "Your 6-digit verification code to change your WorkSpace Connect password is:\n\n"
                + otp + "\n\n"
                + "This code expires in " + validMinutes + " minutes.\n\n"
                + "If you did not request a password change, please contact your administrator immediately.\n\n"
                + "WorkSpace Connect";
        send(to, "Your WorkSpace Connect password change code", body);
    }

    /** Tells an administrator that someone asked for an account. Deliberately leaves out phone and password data. */
    @Async
    public void sendAccountRequestNotice(String to, String requesterName, String requesterEmail, String adminLink) {
        String body = "Hello,\n\n"
                + "A new account request is waiting for your approval in WorkSpace Connect.\n\n"
                + "Name:  " + requesterName + "\n"
                + "Email: " + requesterEmail + "\n\n"
                + "Review it under Admin > Waiting for approval:\n" + adminLink + "\n\n"
                + "Approved accounts start with the Employee role. You can change the role later from the Admin page.\n\n"
                + "WorkSpace Connect";
        send(to, "New WorkSpace Connect account request", body);
    }

    /** Tells a requester their account is approved. Contains no password or other account data. */
    @Async
    public void sendAccountApproved(String to, String fullName, String loginLink) {
        String body = "Hello " + fullName + ",\n\n"
                + "Good news: your WorkSpace Connect account has been approved. You can log in now:\n\n"
                + loginLink + "\n\n"
                + "Sign in with the email and password you used when you requested the account.\n\n"
                + "WorkSpace Connect";
        send(to, "Your WorkSpace Connect account is approved", body);
    }

    private void send(String to, String subject, String body) {
        if (brevoApiKey != null && !brevoApiKey.isBlank()) {
            sendWithBrevo(to, subject, body);
            return;
        }
        JavaMailSender mailSender = sender.getIfAvailable();
        if (mailSender == null || host == null || host.isBlank()) {
            log.warn("Email not sent: no mail provider is configured. Set BREVO_API_KEY and APP_MAIL_FROM, or "
                    + "spring.mail.* in backend/config/application.yml (SPRING_MAIL_HOST, SPRING_MAIL_USERNAME, "
                    + "SPRING_MAIL_PASSWORD environment variables).");
            return;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            if (from != null && !from.isBlank()) {
                message.setFrom(from);
            }
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);
            mailSender.send(message);
        } catch (MailException e) {
            log.error("Email could not be sent", e);
        }
    }

    private void sendWithBrevo(String to, String subject, String body) {
        if (from == null || from.isBlank()) {
            log.warn("Email not sent: APP_MAIL_FROM must be set to a sender address verified in Brevo.");
            return;
        }
        Map<String, Object> payload = Map.of(
                "sender", Map.of("email", from),
                "to", List.of(Map.of("email", to)),
                "subject", subject,
                "textContent", body);
        try {
            http.post()
                    .uri(BREVO_URL)
                    .header("api-key", brevoApiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            log.error("Email could not be sent through Brevo", e);
        }
    }
}
