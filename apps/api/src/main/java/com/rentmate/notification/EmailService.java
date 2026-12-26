package com.rentmate.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final String appBaseUrl;

    public EmailService(
            JavaMailSender mailSender,
            @Value("${rentmate.mail.from-address:no-reply@rentmate.local}") String fromAddress,
            @Value("${rentmate.app-base-url:http://localhost:3000}") String appBaseUrl) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
        this.appBaseUrl = appBaseUrl;
    }

    public void sendVerificationEmail(String toEmail, String rawToken) {
        String verifyUrl = appBaseUrl + "/auth/verify-email?token=" + rawToken;
        sendSafe(
                toEmail,
                "Verify your RentMate AI email",
                "Welcome to RentMate AI.\n\nVerify your email address by visiting:\n"
                        + verifyUrl
                        + "\n\nThis link expires in 24 hours.");
    }

    public void sendPasswordResetEmail(String toEmail, String rawToken) {
        String resetUrl = appBaseUrl + "/auth/reset-password?token=" + rawToken;
        sendSafe(
                toEmail,
                "Reset your RentMate AI password",
                "A password reset was requested for your RentMate AI account.\n\nReset your password at:\n"
                        + resetUrl
                        + "\n\nThis link expires in 1 hour. If you did not request this, ignore this email.");
    }

    public void sendAlertEmail(String toEmail, String title, String messageBody) {
        sendSafe(toEmail, title, messageBody);
    }

    private void sendSafe(String to, String subject, String body) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);
            mailSender.send(message);
        } catch (Exception ex) {
            // Do not fail registration/reset flow if local SMTP is temporarily unreachable; log safely without token/PII.
            log.warn("Failed to dispatch transactional email subject='{}': {}", subject, ex.getMessage());
        }
    }
}
