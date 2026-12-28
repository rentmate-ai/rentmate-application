package com.rentmate.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);
    private static final String DEFAULT_BREVO_ENDPOINT = "https://api.brevo.com/v3/smtp/email";
    private static final Pattern URL_PATTERN = Pattern.compile("(https?://[^\\s<]+)");

    private final JavaMailSender mailSender;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final Executor dispatchExecutor;
    private final String emailProvider;
    private final String fromAddress;
    private final String fromName;
    private final String brevoApiKey;
    private final String brevoEndpoint;
    private final String appBaseUrl;

    @Autowired
    public EmailService(
            JavaMailSender mailSender,
            ObjectMapper objectMapper,
            @Value("${rentmate.mail.provider:auto}") String emailProvider,
            @Value("${rentmate.mail.from-address:no-reply@rentmate.local}") String fromAddress,
            @Value("${rentmate.mail.from-name:RentMate AI}") String fromName,
            @Value("${rentmate.mail.brevo.api-key:}") String brevoApiKey,
            @Value("${rentmate.mail.brevo.endpoint:" + DEFAULT_BREVO_ENDPOINT + "}")
                    String brevoEndpoint,
            @Value("${rentmate.app-base-url:http://localhost:3000}") String appBaseUrl) {
        this(
                mailSender,
                objectMapper,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build(),
                createDefaultExecutor(),
                emailProvider,
                fromAddress,
                fromName,
                brevoApiKey,
                brevoEndpoint,
                appBaseUrl);
    }

    public EmailService(
            JavaMailSender mailSender,
            String fromAddress,
            String appBaseUrl) {
        this(
                mailSender,
                new ObjectMapper(),
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build(),
                Runnable::run,
                "smtp",
                fromAddress,
                "RentMate AI",
                "",
                DEFAULT_BREVO_ENDPOINT,
                appBaseUrl);
    }

    EmailService(
            JavaMailSender mailSender,
            ObjectMapper objectMapper,
            HttpClient httpClient,
            Executor dispatchExecutor,
            String emailProvider,
            String fromAddress,
            String fromName,
            String brevoApiKey,
            String brevoEndpoint,
            String appBaseUrl) {
        this.mailSender = mailSender;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.httpClient = httpClient;
        this.dispatchExecutor = dispatchExecutor != null ? dispatchExecutor : Runnable::run;
        this.emailProvider = emailProvider != null ? emailProvider.trim() : "auto";
        this.fromAddress = fromAddress != null ? fromAddress.trim() : "no-reply@rentmate.local";
        this.fromName = fromName != null && !fromName.isBlank() ? fromName.trim() : "RentMate AI";
        this.brevoApiKey = brevoApiKey != null ? brevoApiKey.trim() : "";
        this.brevoEndpoint =
                brevoEndpoint != null && !brevoEndpoint.isBlank()
                        ? brevoEndpoint.trim()
                        : DEFAULT_BREVO_ENDPOINT;
        this.appBaseUrl =
                appBaseUrl != null
                        ? appBaseUrl.trim().replaceAll("/+$", "")
                        : "http://localhost:3000";
    }

    private static Executor createDefaultExecutor() {
        return Executors.newFixedThreadPool(
                2,
                runnable -> {
                    Thread t = new Thread(runnable, "rentmate-email-dispatch");
                    t.setDaemon(true);
                    return t;
                });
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
                "We received a request to reset your RentMate AI password.\n\nCreate a new password using this link:\n"
                        + resetUrl
                        + "\n\nThis link expires in 1 hour. If you did not request this, you can safely ignore this email.");
    }

    public void sendAlertEmail(String toEmail, String title, String messageBody) {
        sendSafe(toEmail, title, messageBody);
    }

    private void sendSafe(String to, String subject, String body) {
        if (to == null || to.isBlank() || !to.contains("@")) {
            return;
        }
        String recipient = to.trim();
        String cleanSubject = subject != null && !subject.isBlank() ? subject.trim() : "RentMate AI Notification";
        String cleanBody = body != null ? body : "";
        try {
            dispatchExecutor.execute(() -> dispatchNow(recipient, cleanSubject, cleanBody));
        } catch (Exception ex) {
            log.warn("Failed to queue email subject='{}': {}", cleanSubject, ex.getMessage());
        }
    }

    void dispatchNow(String to, String subject, String body) {
        try {
            if (shouldUseBrevo()) {
                if (brevoApiKey.isEmpty()) {
                    log.warn(
                            "EMAIL_PROVIDER=brevo is selected but BREVO_API_KEY is empty; skipping email subject='{}'",
                            subject);
                    return;
                }
                sendViaBrevo(to, subject, body);
                return;
            }
            if (mailSender == null) {
                log.warn("No JavaMailSender configured; skipping SMTP email subject='{}'", subject);
                return;
            }
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);
            mailSender.send(message);
        } catch (Exception ex) {
            // Never fail user flows if external email API or SMTP is temporarily unreachable.
            log.warn("Failed to dispatch transactional email subject='{}': {}", subject, ex.getMessage());
        }
    }

    private boolean shouldUseBrevo() {
        if ("brevo".equalsIgnoreCase(emailProvider)) {
            return true;
        }
        if ("smtp".equalsIgnoreCase(emailProvider)) {
            return false;
        }
        return !brevoApiKey.isEmpty();
    }

    private void sendViaBrevo(String to, String subject, String textBody) throws Exception {
        Map<String, Object> payload =
                Map.of(
                        "sender", Map.of("name", fromName, "email", fromAddress),
                        "to", List.of(Map.of("email", to)),
                        "subject", subject,
                        "textContent", textBody,
                        "htmlContent", buildHtmlBody(subject, textBody));

        String json = objectMapper.writeValueAsString(payload);
        HttpRequest req =
                HttpRequest.newBuilder()
                        .uri(URI.create(brevoEndpoint))
                        .timeout(Duration.ofSeconds(12))
                        .header("api-key", brevoApiKey)
                        .header("Content-Type", "application/json")
                        .header("Accept", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json))
                        .build();

        HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() < 200 || res.statusCode() >= 300) {
            log.warn(
                    "Brevo API returned status={} while sending subject='{}': {}",
                    res.statusCode(),
                    subject,
                    res.body());
        }
    }

    static String buildHtmlBody(String subject, String textBody) {
        String escapedSubject = escapeHtml(subject);
        String escapedBody = escapeHtml(textBody);
        Matcher urlMatcher = URL_PATTERN.matcher(escapedBody);
        StringBuilder linkedBody = new StringBuilder();
        while (urlMatcher.find()) {
            String url = urlMatcher.group(1);
            urlMatcher.appendReplacement(
                    linkedBody,
                    "<a href=\""
                            + Matcher.quoteReplacement(url)
                            + "\" style=\"color:#4f46e5;font-weight:600;\">"
                            + Matcher.quoteReplacement(url)
                            + "</a>");
        }
        urlMatcher.appendTail(linkedBody);
        String paragraphs = linkedBody.toString().replace("\n", "<br/>");

        return "<div style=\"font-family:Arial,sans-serif;max-width:560px;margin:0 auto;padding:24px;"
                + "background:#f8fafc;color:#0f172a;\">"
                + "<div style=\"background:#ffffff;border:1px solid #e2e8f0;border-radius:12px;padding:20px;\">"
                + "<p style=\"margin:0 0 8px;font-size:12px;font-weight:700;color:#4f46e5;letter-spacing:0.04em;\">RENTMATE AI</p>"
                + "<h2 style=\"margin:0 0 14px;font-size:18px;color:#0f172a;\">"
                + escapedSubject
                + "</h2>"
                + "<div style=\"font-size:14px;line-height:1.6;color:#334155;\">"
                + paragraphs
                + "</div>"
                + "</div>"
                + "</div>";
    }

    private static String escapeHtml(String input) {
        if (input == null) {
            return "";
        }
        return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
