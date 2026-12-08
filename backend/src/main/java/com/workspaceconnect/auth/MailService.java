package com.workspaceconnect.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Sends the app's emails over SMTP. The SMTP settings live in {@code backend/config/application.yml} or in the
 * SMTP_* environment variables (see README). If no SMTP host is set, nothing is sent and a warning is logged.
 * Runs on a separate thread so the response time of a request never reveals whether an email was sent.
 */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    private final ObjectProvider<JavaMailSender> sender;
    private final String host;
    private final String from;

    public MailService(ObjectProvider<JavaMailSender> sender,
                       @Value("${spring.mail.host:}") String host,
                       @Value("${app.mail.from:${spring.mail.username:}}") String from) {
        this.sender = sender;
        this.host = host;
        this.from = from;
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
        JavaMailSender mailSender = sender.getIfAvailable();
        if (mailSender == null || host == null || host.isBlank()) {
            log.warn("Email not sent: SMTP is not configured. Set spring.mail.* in backend/config/application.yml "
                    + "or the SMTP_HOST, SMTP_USERNAME and SMTP_PASSWORD environment variables.");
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
}
