package com.rentmate.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class EmailServiceTest {

    @Test
    void dispatchesViaBrevoHttpsApiWhenApiKeyConfigured() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        AtomicReference<String> capturedApiKey = new AtomicReference<>();
        AtomicReference<String> capturedBody = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/v3/smtp/email",
                exchange -> {
                    capturedApiKey.set(exchange.getRequestHeaders().getFirst("api-key"));
                    capturedBody.set(
                            new String(
                                    exchange.getRequestBody().readAllBytes(),
                                    StandardCharsets.UTF_8));
                    byte[] resp = "{\"messageId\":\"<msg-1>\"}".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(201, resp.length);
                    exchange.getResponseBody().write(resp);
                    exchange.close();
                });
        server.start();
        try {
            JavaMailSender mailSender = mock(JavaMailSender.class);
            String endpoint =
                    "http://127.0.0.1:" + server.getAddress().getPort() + "/v3/smtp/email";
            EmailService service =
                    new EmailService(
                            mailSender,
                            mapper,
                            HttpClient.newHttpClient(),
                            Runnable::run,
                            "auto",
                            "alerts@rentmate.test",
                            "RentMate AI",
                            "xkeysib-test-secret",
                            endpoint,
                            "https://rentmateai.vercel.app");

            service.sendAlertEmail(
                    "owner@example.com",
                    "New inquiry for \"3BHK Golf Edge\"",
                    "Seeker Asha sent a message.\nReply at https://rentmateai.vercel.app/inquiries");

            assertThat(capturedApiKey.get()).isEqualTo("xkeysib-test-secret");
            JsonNode payload = mapper.readTree(capturedBody.get());
            assertThat(payload.path("sender").path("email").asText())
                    .isEqualTo("alerts@rentmate.test");
            assertThat(payload.path("sender").path("name").asText()).isEqualTo("RentMate AI");
            assertThat(payload.path("to").get(0).path("email").asText())
                    .isEqualTo("owner@example.com");
            assertThat(payload.path("subject").asText())
                    .isEqualTo("New inquiry for \"3BHK Golf Edge\"");
            assertThat(payload.path("textContent").asText()).contains("Seeker Asha sent a message.");
            assertThat(payload.path("htmlContent").asText())
                    .contains("href=\"https://rentmateai.vercel.app/inquiries\"");
            verify(mailSender, never()).send(any(SimpleMailMessage.class));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void fallsBackToJavaMailSenderWhenBrevoKeyMissing() throws IOException {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        EmailService service =
                new EmailService(
                        mailSender,
                        new ObjectMapper(),
                        HttpClient.newHttpClient(),
                        Runnable::run,
                        "auto",
                        "no-reply@rentmate.local",
                        "RentMate AI",
                        "",
                        "https://api.brevo.com/v3/smtp/email",
                        "http://localhost:3000");

        service.sendAlertEmail("user@example.com", "Saved Search Match", "Found a 2BHK in Pune.");

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        assertThat(captor.getValue().getTo()).containsExactly("user@example.com");
        assertThat(captor.getValue().getFrom()).isEqualTo("no-reply@rentmate.local");
        assertThat(captor.getValue().getSubject()).isEqualTo("Saved Search Match");
        assertThat(captor.getValue().getText()).isEqualTo("Found a 2BHK in Pune.");
    }
}
