package com.peakpass.service;

import com.peakpass.config.EmailVerificationProperties;
import com.peakpass.exception.MailConfigurationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BrevoVerificationEmailSenderTest {

    @Mock
    private RestClient.Builder restClientBuilder;
    @Mock
    private RestClient restClient;
    @Mock
    private RestClient.RequestBodyUriSpec requestBodyUriSpec;
    @Mock
    private RestClient.RequestBodySpec requestBodySpec;
    @Mock
    private RestClient.ResponseSpec responseSpec;

    private EmailVerificationProperties properties;
    private BrevoVerificationEmailSender sender;

    @BeforeEach
    void setUp() {
        properties = new EmailVerificationProperties();
        properties.setBrevoApiKey("xkeysib_test_dummy_key_000");
        properties.setFrom("verified@peakpass.in");
        properties.setFromName("PeakPass");
        properties.setBrevoApiBaseUrl("https://api.brevo.com/v3");

        when(restClientBuilder.baseUrl("https://api.brevo.com/v3")).thenReturn(restClientBuilder);
        when(restClientBuilder.build()).thenReturn(restClient);

        sender = new BrevoVerificationEmailSender(properties, restClientBuilder);
    }

    @Test
    void assertConfigured_rejectsMissingAndPlaceholderValues() {
        properties.setBrevoApiKey("");
        properties.setFrom("");
        MailConfigurationException missingEx = assertThrows(MailConfigurationException.class, sender::assertConfigured);
        assertTrue(missingEx.getMessage().contains("BREVO_API_KEY"));
        assertTrue(missingEx.getMessage().contains("MAIL_FROM"));

        properties.setBrevoApiKey("replace_with_brevo_api_key");
        properties.setFrom("verified@peakpass.in");
        MailConfigurationException placeholderEx =
                assertThrows(MailConfigurationException.class, sender::assertConfigured);
        assertTrue(placeholderEx.getMessage().contains("placeholder"));
        assertTrue(placeholderEx.getMessage().contains("BREVO_API_KEY"));
        verifyNoInteractions(restClient);
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendVerificationOtpEmail_postsExpectedPayloadAndHeadersToBrevoApi() {
        when(restClient.post()).thenReturn(requestBodyUriSpec);
        when(requestBodyUriSpec.uri("/smtp/email")).thenReturn(requestBodySpec);
        when(requestBodySpec.header(anyString(), anyString())).thenReturn(requestBodySpec);
        when(requestBodySpec.contentType(MediaType.APPLICATION_JSON)).thenReturn(requestBodySpec);
        when(requestBodySpec.accept(MediaType.APPLICATION_JSON)).thenReturn(requestBodySpec);
        when(requestBodySpec.body(any(Map.class))).thenReturn(requestBodySpec);
        when(requestBodySpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.toBodilessEntity()).thenReturn(ResponseEntity.status(HttpStatus.CREATED).build());

        sender.sendVerificationOtpEmail("host@example.com", "Aditya", "482913", 5L);

        verify(requestBodySpec).header("api-key", "xkeysib_test_dummy_key_000");
        verify(requestBodySpec).contentType(MediaType.APPLICATION_JSON);

        ArgumentCaptor<Map<String, Object>> bodyCaptor = ArgumentCaptor.forClass(Map.class);
        verify(requestBodySpec).body(bodyCaptor.capture());

        Map<String, Object> body = bodyCaptor.getValue();
        Map<String, Object> senderObj = (Map<String, Object>) body.get("sender");
        assertEquals("PeakPass", senderObj.get("name"));
        assertEquals("verified@peakpass.in", senderObj.get("email"));

        List<Map<String, Object>> toList = (List<Map<String, Object>>) body.get("to");
        assertEquals(1, toList.size());
        assertEquals("host@example.com", toList.getFirst().get("email"));
        assertEquals("Aditya", toList.getFirst().get("name"));

        assertEquals("Your PeakPass Email Verification Code", body.get("subject"));
        assertTrue(String.valueOf(body.get("htmlContent")).contains("482913"));
        assertTrue(String.valueOf(body.get("textContent")).contains("482913"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendVerificationOtpEmail_handlesBrevoHttpErrorsWithoutExposingSecretOrOtp() {
        when(restClient.post()).thenReturn(requestBodyUriSpec);
        when(requestBodyUriSpec.uri("/smtp/email")).thenReturn(requestBodySpec);
        when(requestBodySpec.header(anyString(), anyString())).thenReturn(requestBodySpec);
        when(requestBodySpec.contentType(MediaType.APPLICATION_JSON)).thenReturn(requestBodySpec);
        when(requestBodySpec.accept(MediaType.APPLICATION_JSON)).thenReturn(requestBodySpec);
        when(requestBodySpec.body(any(Map.class))).thenReturn(requestBodySpec);
        when(requestBodySpec.retrieve()).thenReturn(responseSpec);

        when(responseSpec.toBodilessEntity())
                .thenThrow(new RestClientResponseException(
                        "Unauthorized",
                        HttpStatus.UNAUTHORIZED.value(),
                        "Unauthorized",
                        HttpHeaders.EMPTY,
                        "{\"message\":\"We have detected you are using an unrecognised IP address\",\"code\":\"unauthorized\"}".getBytes(StandardCharsets.UTF_8),
                        StandardCharsets.UTF_8
                ))
                .thenThrow(new RestClientResponseException(
                        "Forbidden",
                        HttpStatus.FORBIDDEN.value(),
                        "Forbidden",
                        HttpHeaders.EMPTY,
                        "{\"message\":\"Missing SMTP permission\",\"code\":\"permission_denied\"}".getBytes(StandardCharsets.UTF_8),
                        StandardCharsets.UTF_8
                ))
                .thenThrow(new RestClientResponseException(
                        "Bad Request",
                        HttpStatus.BAD_REQUEST.value(),
                        "Bad Request",
                        HttpHeaders.EMPTY,
                        "{\"message\":\"Invalid sender\",\"code\":\"invalid_parameter\"}".getBytes(StandardCharsets.UTF_8),
                        StandardCharsets.UTF_8
                ));

        MailConfigurationException ipEx = assertThrows(MailConfigurationException.class,
                () -> sender.sendVerificationOtpEmail("host@example.com", "Aditya", "482913", 5L));
        assertTrue(ipEx.getMessage().contains("HTTP 401"));
        assertTrue(ipEx.getMessage().contains("unrecognised IP address"));
        assertFalse(ipEx.getMessage().contains("xkeysib_test_dummy_key_000"));
        assertFalse(ipEx.getMessage().contains("482913"));

        MailConfigurationException permEx = assertThrows(MailConfigurationException.class,
                () -> sender.sendVerificationOtpEmail("host@example.com", "Aditya", "482913", 5L));
        assertTrue(permEx.getMessage().contains("HTTP 403"));
        assertTrue(permEx.getMessage().contains("Missing SMTP permission"));
        assertFalse(permEx.getMessage().contains("xkeysib_test_dummy_key_000"));
        assertFalse(permEx.getMessage().contains("482913"));

        MailConfigurationException badSenderEx = assertThrows(MailConfigurationException.class,
                () -> sender.sendVerificationOtpEmail("host@example.com", "Aditya", "482913", 5L));
        assertTrue(badSenderEx.getMessage().contains("HTTP 400"));
        assertTrue(badSenderEx.getMessage().contains("Invalid sender"));
        assertFalse(badSenderEx.getMessage().contains("482913"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void sendVerificationOtpEmail_handlesNetworkErrorsSafely() {
        when(restClient.post()).thenReturn(requestBodyUriSpec);
        when(requestBodyUriSpec.uri("/smtp/email")).thenReturn(requestBodySpec);
        when(requestBodySpec.header(anyString(), anyString())).thenReturn(requestBodySpec);
        when(requestBodySpec.contentType(MediaType.APPLICATION_JSON)).thenReturn(requestBodySpec);
        when(requestBodySpec.accept(MediaType.APPLICATION_JSON)).thenReturn(requestBodySpec);
        when(requestBodySpec.body(any(Map.class))).thenReturn(requestBodySpec);
        when(requestBodySpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.toBodilessEntity()).thenThrow(new RestClientException("Connection timed out"));

        MailConfigurationException netEx = assertThrows(MailConfigurationException.class,
                () -> sender.sendVerificationOtpEmail("host@example.com", "Aditya", "482913", 5L));
        assertTrue(netEx.getMessage().contains("Brevo API"));
        assertFalse(netEx.getMessage().contains("xkeysib_test_dummy_key_000"));
        assertFalse(netEx.getMessage().contains("482913"));
    }
}
