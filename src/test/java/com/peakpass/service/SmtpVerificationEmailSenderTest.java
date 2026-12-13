package com.peakpass.service;

import com.peakpass.config.EmailVerificationProperties;
import com.peakpass.exception.MailConfigurationException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SmtpVerificationEmailSenderTest {

    @Test
    @SuppressWarnings("unchecked")
    void assertConfigured_rejectsPlaceholderSmtpValuesClearly() {
        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(mock(JavaMailSender.class));

        EmailVerificationProperties props = new EmailVerificationProperties();
        props.setFrom("no-reply@peakpass.in");

        SmtpVerificationEmailSender sender = new SmtpVerificationEmailSender(provider, props);
        ReflectionTestUtils.setField(sender, "mailHost", "sandbox.smtp.mailtrap.io");
        ReflectionTestUtils.setField(sender, "mailPort", 587);
        ReflectionTestUtils.setField(sender, "mailUsername", "your-mailtrap-username");
        ReflectionTestUtils.setField(sender, "mailPassword", "your-mailtrap-password");

        MailConfigurationException ex = assertThrows(MailConfigurationException.class, sender::assertConfigured);
        assertTrue(ex.getMessage().contains("placeholder"));
        assertTrue(ex.getMessage().contains("MAIL_USERNAME"));
        assertTrue(ex.getMessage().contains("MAIL_PASSWORD"));
    }
}
