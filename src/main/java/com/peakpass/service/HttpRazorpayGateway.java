package com.peakpass.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.peakpass.config.RazorpayProperties;
import com.peakpass.exception.InvalidBookingRequestException;
import com.peakpass.exception.PaymentGatewayException;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@Profile("!benchmark")
public class HttpRazorpayGateway implements RazorpayGateway {

    private final RazorpayProperties properties;
    private final RestClient restClient;

    @Autowired
    public HttpRazorpayGateway(RazorpayProperties properties, ObjectProvider<RestClient.Builder> builderProvider) {
        this(properties, builderProvider.getIfAvailable(RestClient::builder));
    }

    HttpRazorpayGateway(RazorpayProperties properties, RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.restClient = restClientBuilder.baseUrl(properties.getApiBaseUrl()).build();
    }

    @Override
    public RazorpayOrderResult createOrder(
            BigDecimal amount,
            String currency,
            String receipt,
            Map<String, String> notes
    ) {
        ensureCredentialsConfigured();
        // Razorpay API requires amounts in smallest currency unit (paise for INR).
        long externalSubunits = validateAndScaleToSubunits(amount);

        Map<String, Object> body = Map.of(
                "amount", externalSubunits,
                "currency", currency,
                "receipt", receipt,
                "notes", notes
        );

        try {
            Map<String, Object> response = restClient.post()
                    .uri("/orders")
                    .header(HttpHeaders.AUTHORIZATION, basicAuthHeader())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {
                    });

            if (response == null || response.get("id") == null || response.get("amount") == null) {
                throw new PaymentGatewayException("Razorpay order creation returned empty response");
            }

            long responseSubunits = ((Number) response.get("amount")).longValue();
            return new RazorpayOrderResult(
                    String.valueOf(response.get("id")),
                    BigDecimal.valueOf(responseSubunits, 2),
                    String.valueOf(response.get("currency")),
                    String.valueOf(response.get("status"))
            );
        } catch (RestClientException ex) {
            log.error("Razorpay createOrder failed for receipt={}: {}", receipt, ex.getMessage());
            throw new PaymentGatewayException("Failed to create Razorpay order", ex);
        }
    }

    @Override
    public RazorpayRefundResult refundPayment(String razorpayPaymentId, BigDecimal amount, String reason) {
        ensureCredentialsConfigured();
        long externalSubunits = validateAndScaleToSubunits(amount);

        Map<String, Object> body = Map.of(
                "amount", externalSubunits,
                "notes", Map.of("reason", reason)
        );

        try {
            Map<String, Object> response = restClient.post()
                    .uri("/payments/{paymentId}/refund", razorpayPaymentId)
                    .header(HttpHeaders.AUTHORIZATION, basicAuthHeader())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {
                    });

            if (response == null || response.get("id") == null) {
                throw new PaymentGatewayException("Razorpay refund returned empty response");
            }

            return new RazorpayRefundResult(
                    String.valueOf(response.get("id")),
                    String.valueOf(response.get("status"))
            );
        } catch (RestClientException ex) {
            log.error("Razorpay refund failed for paymentId={}: {}", razorpayPaymentId, ex.getMessage());
            throw new PaymentGatewayException("Failed to initiate Razorpay refund for " + razorpayPaymentId, ex);
        }
    }

    private long validateAndScaleToSubunits(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidBookingRequestException("Payment amount must be greater than zero");
        }
        try {
            return amount.movePointRight(2).longValueExact();
        } catch (ArithmeticException ex) {
            throw new InvalidBookingRequestException(
                    "Payment amount cannot have more than 2 decimal places: " + amount);
        }
    }

    private void ensureCredentialsConfigured() {
        if (properties.getKeyId() == null || properties.getKeyId().isBlank()
                || properties.getKeySecret() == null || properties.getKeySecret().isBlank()) {
            throw new PaymentGatewayException(
                    "Razorpay Test Mode credentials (RAZORPAY_KEY_ID / RAZORPAY_KEY_SECRET) are not configured");
        }
    }

    private String basicAuthHeader() {
        String raw = properties.getKeyId().trim() + ":" + properties.getKeySecret().trim();
        return "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }
}
