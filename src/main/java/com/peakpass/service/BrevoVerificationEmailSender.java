package com.peakpass.service;

import com.peakpass.config.EmailVerificationProperties;
import com.peakpass.exception.MailConfigurationException;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
public class BrevoVerificationEmailSender implements VerificationEmailSender {

    private static final String DEFAULT_BREVO_API_BASE_URL = "https://api.brevo.com/v3";
    private static final String DEFAULT_SENDER_NAME = "PeakPass";
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private final EmailVerificationProperties properties;
    private final RestClient restClient;

    @Autowired
    public BrevoVerificationEmailSender(
            EmailVerificationProperties properties,
            ObjectProvider<RestClient.Builder> builderProvider
    ) {
        this(properties, builderProvider.getIfAvailable(RestClient::builder));
    }

    BrevoVerificationEmailSender(
            EmailVerificationProperties properties,
            RestClient.Builder restClientBuilder
    ) {
        this.properties = properties;
        String baseUrl = isBlank(properties.getBrevoApiBaseUrl())
                ? DEFAULT_BREVO_API_BASE_URL
                : properties.getBrevoApiBaseUrl().trim();
        this.restClient = restClientBuilder.baseUrl(baseUrl).build();
    }

    @PostConstruct
    void logConfigurationDiagnostics() {
        String key = properties.getBrevoApiKey();
        boolean keyPresent = !isBlank(key);
        int keyLength = keyPresent ? key.trim().length() : 0;
        log.info("[Brevo] Email sender initialized: apiKeyPresent={}, apiKeyLength={}, fromConfigured={}",
                keyPresent, keyLength, !isBlank(properties.getFrom()));
    }

    @Override
    public void assertConfigured() {
        List<String> missing = new ArrayList<>();
        if (isBlank(properties.getBrevoApiKey())) {
            missing.add("BREVO_API_KEY");
        }
        if (isBlank(properties.getFrom())) {
            missing.add("MAIL_FROM");
        }
        if (!missing.isEmpty()) {
            throw new MailConfigurationException(
                    "Email verification is not configured on the server. Set these environment variables: "
                            + String.join(", ", missing));
        }

        List<String> placeholders = new ArrayList<>();
        if (looksLikePlaceholder(properties.getBrevoApiKey())) {
            placeholders.add("BREVO_API_KEY");
        }
        if (looksLikePlaceholder(properties.getFrom())) {
            placeholders.add("MAIL_FROM");
        }
        if (!placeholders.isEmpty()) {
            throw new MailConfigurationException(
                    "Email settings still contain example placeholders (" + String.join(", ", placeholders)
                            + "). Replace them with your real Brevo API key and verified sender email.");
        }
    }

    @Override
    public void sendVerificationOtpEmail(
            String recipientEmail,
            String recipientName,
            String otpCode,
            long ttlMinutes
    ) {
        assertConfigured();

        String senderEmail = properties.getFrom().trim();
        String senderName = isBlank(properties.getFromName()) ? DEFAULT_SENDER_NAME : properties.getFromName().trim();

        Map<String, Object> sender = Map.of(
                "name", senderName,
                "email", senderEmail
        );

        Map<String, Object> recipient = new LinkedHashMap<>();
        recipient.put("email", recipientEmail);
        if (!isBlank(recipientName)) {
            recipient.put("name", recipientName.trim());
        }

        Map<String, Object> payload = Map.of(
                "sender", sender,
                "to", List.of(recipient),
                "subject", "Your PeakPass Email Verification Code",
                "htmlContent", buildHtmlBody(recipientName, otpCode, ttlMinutes),
                "textContent", buildPlainTextBody(recipientName, otpCode, ttlMinutes)
        );

        String apiKey = properties.getBrevoApiKey().trim();
        log.info("[Brevo] Dispatching OTP verification email via POST /smtp/email (apiKeyPresent=true, apiKeyLength={}, api-key=[configured secret])",
                apiKey.length());

        try {
            restClient.post()
                    .uri("/smtp/email")
                    .header("api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            String safeDetail = extractSafeErrorDetail(
                    ex.getResponseBodyAsString(StandardCharsets.UTF_8), apiKey, otpCode);
            log.error("Brevo transactional email API failed with HTTP status={}, detail={}",
                    status, safeDetail != null ? safeDetail : "(no details)");
            if (status == 401) {
                if (safeDetail != null && (safeDetail.toLowerCase(Locale.ROOT).contains("ip")
                        || safeDetail.toLowerCase(Locale.ROOT).contains("authorised_ips"))) {
                    throw new MailConfigurationException(
                            "Brevo rejected this server IP address (HTTP 401): " + safeDetail, ex);
                }
                throw new MailConfigurationException(
                        "Brevo API authentication failed (HTTP 401): "
                                + (safeDetail != null ? safeDetail : "Verify BREVO_API_KEY configuration."),
                        ex);
            }
            if (status == 403) {
                throw new MailConfigurationException(
                        "Brevo API permission denied (HTTP 403). Confirm the restricted API key has Transactional Email permissions: "
                                + (safeDetail != null ? safeDetail : "Forbidden"),
                        ex);
            }
            if (status == 400) {
                throw new MailConfigurationException(
                        "Brevo rejected the verification email request (HTTP 400): "
                                + (safeDetail != null ? safeDetail : "Confirm MAIL_FROM is a verified Brevo sender."),
                        ex);
            }
            throw new MailConfigurationException(
                    "Unable to deliver verification OTP email via Brevo API right now (HTTP " + status + ")"
                            + (safeDetail != null ? ": " + safeDetail : "."),
                    ex);
        } catch (RestClientException ex) {
            log.error("Brevo transactional email API request failed due to network or client error: {}",
                    ex.getClass().getSimpleName());
            throw new MailConfigurationException(
                    "Unable to reach Brevo API to send verification OTP email right now.", ex);
        }
    }

    private String buildPlainTextBody(String recipientName, String otpCode, long ttlMinutes) {
        String name = !isBlank(recipientName) ? recipientName.trim() : "there";
        return """
                PeakPass - Email Verification Code

                Hi %s,

                Use this 6-digit OTP to verify your email address on PeakPass:

                %s

                This code expires in %d minutes and can only be used once.

                Security notice: If you did not request this verification code, ignore this email and do not share this code with anyone.
                """.formatted(name, otpCode, ttlMinutes);
    }

    private String buildHtmlBody(String recipientName, String otpCode, long ttlMinutes) {
        String safeName = HtmlUtils.htmlEscape(!isBlank(recipientName) ? recipientName.trim() : "there");
        String safeOtp = HtmlUtils.htmlEscape(otpCode);
        return """
                <!DOCTYPE html>
                <html lang="en">
                <body style="margin:0;padding:24px;background:#0d0d14;color:#f3f4f6;font-family:Arial,Helvetica,sans-serif;">
                  <div style="max-width:540px;margin:0 auto;background:#161622;border:1px solid #2b2b3f;border-radius:12px;overflow:hidden;">
                    <div style="padding:22px 28px;border-bottom:1px solid #262638;background:linear-gradient(135deg,#1d1633,#161622);">
                      <div style="font-size:20px;font-weight:700;letter-spacing:0.04em;color:#ffffff;">PEAKPASS</div>
                      <div style="font-size:12px;color:#a78bfa;margin-top:4px;">Event Ticketing &amp; Host Platform</div>
                    </div>
                    <div style="padding:28px;">
                      <h2 style="margin:0 0 12px;font-size:20px;color:#ffffff;">Verify your email address</h2>
                      <p style="margin:0 0 18px;font-size:14px;line-height:1.6;color:#d1d5db;">
                        Hi %s, enter this 6-digit verification code on PeakPass to verify your email and unlock event hosting:
                      </p>
                      <div style="margin:22px 0;padding:18px 20px;background:#11111a;border:1px solid #4c1d95;border-radius:10px;text-align:center;">
                        <span style="font-family:'Courier New',Courier,monospace;font-size:34px;font-weight:700;letter-spacing:10px;color:#ffffff;">%s</span>
                      </div>
                      <p style="margin:0 0 18px;font-size:13px;line-height:1.6;color:#9ca3af;">
                        This OTP expires in <strong>%d minutes</strong> and can only be used once.
                      </p>
                      <div style="padding:14px;border-radius:8px;background:#11111a;border:1px solid #262638;font-size:12px;line-height:1.5;color:#9ca3af;">
                        Security notice: If you did not request this verification code on PeakPass, ignore this email and never share your OTP with anyone.
                      </div>
                    </div>
                  </div>
                </body>
                </html>
                """.formatted(safeName, safeOtp, ttlMinutes);
    }

    private String extractSafeErrorDetail(String responseBody, String apiKey, String otpCode) {
        if (isBlank(responseBody)) {
            return null;
        }
        String detail = responseBody.trim();
        try {
            JsonNode node = JSON_MAPPER.readTree(detail);
            String message = node.hasNonNull("message") ? node.get("message").asString(null) : null;
            String code = node.hasNonNull("code") ? node.get("code").asString(null) : null;
            if (!isBlank(message) && !isBlank(code)) {
                detail = "[" + code + "] " + message;
            } else if (!isBlank(message)) {
                detail = message;
            } else if (!isBlank(code)) {
                detail = code;
            }
        } catch (Exception ignored) {
            // Fall back to sanitized raw response body text when not JSON
        }
        if (!isBlank(apiKey)) {
            detail = detail.replace(apiKey, "[REDACTED]");
        }
        if (!isBlank(otpCode)) {
            detail = detail.replace(otpCode, "[REDACTED]");
        }
        return detail.length() > 300 ? detail.substring(0, 300) : detail;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private boolean looksLikePlaceholder(String value) {
        String lower = value.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("replace_with_")
                || lower.startsWith("your-brevo-")
                || lower.startsWith("your-");
    }
}
