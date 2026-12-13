package com.peakpass.service;

import com.peakpass.config.EmailVerificationProperties;
import com.peakpass.exception.MailConfigurationException;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Slf4j
@Service
@RequiredArgsConstructor
public class SmtpVerificationEmailSender implements VerificationEmailSender {

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final EmailVerificationProperties properties;

    @Value("${spring.mail.host:}")
    private String mailHost;

    @Value("${spring.mail.port:0}")
    private int mailPort;

    @Value("${spring.mail.username:}")
    private String mailUsername;

    @Value("${spring.mail.password:}")
    private String mailPassword;

    @Override
    public void assertConfigured() {
        List<String> missing = new ArrayList<>();
        if (isBlank(mailHost)) {
            missing.add("MAIL_HOST");
        }
        if (mailPort <= 0) {
            missing.add("MAIL_PORT");
        }
        if (isBlank(mailUsername)) {
            missing.add("MAIL_USERNAME");
        }
        if (isBlank(mailPassword)) {
            missing.add("MAIL_PASSWORD");
        }
        if (isBlank(properties.getFrom())) {
            missing.add("MAIL_FROM");
        }

        if (!missing.isEmpty() || mailSenderProvider.getIfAvailable() == null) {
            throw new MailConfigurationException(
                    "Email verification is not configured on the server. Set these environment variables in .env: "
                            + String.join(", ", missing.isEmpty() ? List.of("MAIL_HOST") : missing));
        }

        List<String> placeholders = new ArrayList<>();
        if (looksLikePlaceholder(mailHost)) {
            placeholders.add("MAIL_HOST");
        }
        if (looksLikePlaceholder(mailUsername)) {
            placeholders.add("MAIL_USERNAME");
        }
        if (looksLikePlaceholder(mailPassword)) {
            placeholders.add("MAIL_PASSWORD");
        }
        if (looksLikePlaceholder(properties.getFrom())) {
            placeholders.add("MAIL_FROM");
        }

        if (!placeholders.isEmpty()) {
            throw new MailConfigurationException(
                    "SMTP settings in .env still contain example placeholders (" + String.join(", ", placeholders)
                            + "). Replace them with your real Brevo, Mailtrap, or Gmail App Password credentials and restart the backend.");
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
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            throw new MailConfigurationException(
                    "SMTP mail sender is unavailable. Verify MAIL_HOST, MAIL_PORT, MAIL_USERNAME, MAIL_PASSWORD, and MAIL_FROM.");
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(properties.getFrom().trim());
            helper.setTo(recipientEmail);
            helper.setSubject("Your PeakPass Email Verification Code");
            helper.setText(
                    buildPlainTextBody(recipientName, otpCode, ttlMinutes),
                    buildHtmlBody(recipientName, otpCode, ttlMinutes)
            );
            mailSender.send(message);
        } catch (MailAuthenticationException ex) {
            log.error("SMTP authentication failed for host={} port={}", mailHost, mailPort, ex);
            throw new MailConfigurationException(
                    "SMTP authentication failed for " + mailHost + ". Check MAIL_USERNAME and MAIL_PASSWORD and restart the backend.",
                    ex);
        } catch (MailException | MessagingException ex) {
            log.error("Failed to send OTP email via SMTP host={} port={}", mailHost, mailPort, ex);
            throw new MailConfigurationException(
                    "Unable to deliver verification OTP email via " + mailHost + ":" + mailPort
                            + ". Check your SMTP configuration and network access.",
                    ex);
        }
    }

    private String buildPlainTextBody(String recipientName, String otpCode, long ttlMinutes) {
        String name = recipientName != null && !recipientName.isBlank() ? recipientName.trim() : "there";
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
        String safeName = HtmlUtils.htmlEscape(recipientName != null && !recipientName.isBlank() ? recipientName.trim() : "there");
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

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private boolean looksLikePlaceholder(String value) {
        String lower = value.trim().toLowerCase(Locale.ROOT);
        return lower.startsWith("replace_with_")
                || lower.startsWith("your-mailtrap-")
                || lower.startsWith("your-gmail")
                || lower.startsWith("your-16-char");
    }
}
