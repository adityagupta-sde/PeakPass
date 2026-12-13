package com.peakpass.service;

import com.peakpass.config.RazorpayProperties;
import com.peakpass.exception.InvalidBookingRequestException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HttpRazorpayGatewayTest {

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

    private HttpRazorpayGateway gateway;

    @BeforeEach
    void setUp() {
        RazorpayProperties properties = new RazorpayProperties();
        properties.setKeyId("rzp_test_123");
        properties.setKeySecret("secret_456");
        properties.setApiBaseUrl("https://api.razorpay.com/v1");

        when(restClientBuilder.baseUrl("https://api.razorpay.com/v1")).thenReturn(restClientBuilder);
        when(restClientBuilder.build()).thenReturn(restClient);

        gateway = new HttpRazorpayGateway(properties, restClientBuilder);
    }

    @Test
    @SuppressWarnings("unchecked")
    void createOrder_convertsRupeesToPaiseAtExternalBoundaryAndReturnsRupees() {
        when(restClient.post()).thenReturn(requestBodyUriSpec);
        when(requestBodyUriSpec.uri("/orders")).thenReturn(requestBodySpec);
        when(requestBodySpec.header(anyString(), anyString())).thenReturn(requestBodySpec);
        when(requestBodySpec.contentType(MediaType.APPLICATION_JSON)).thenReturn(requestBodySpec);
        when(requestBodySpec.body(any(Map.class))).thenReturn(requestBodySpec);
        when(requestBodySpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.body(any(ParameterizedTypeReference.class))).thenReturn(Map.of(
                "id", "order_INR499",
                "amount", 49900L,
                "currency", "INR",
                "status", "created"
        ));

        RazorpayGateway.RazorpayOrderResult result = gateway.createOrder(
                new BigDecimal("499.00"),
                "INR",
                "RES-001",
                Map.of("reservationId", "RES-001")
        );

        ArgumentCaptor<Map<String, Object>> bodyCaptor = ArgumentCaptor.forClass(Map.class);
        verify(requestBodySpec).body(bodyCaptor.capture());

        assertEquals(49900L, bodyCaptor.getValue().get("amount"));
        assertEquals("order_INR499", result.orderId());
        assertEquals(new BigDecimal("499.00"), result.amount());
    }

    @Test
    @SuppressWarnings("unchecked")
    void createOrder_preservesExactFractionalRupees() {
        when(restClient.post()).thenReturn(requestBodyUriSpec);
        when(requestBodyUriSpec.uri("/orders")).thenReturn(requestBodySpec);
        when(requestBodySpec.header(anyString(), anyString())).thenReturn(requestBodySpec);
        when(requestBodySpec.contentType(MediaType.APPLICATION_JSON)).thenReturn(requestBodySpec);
        when(requestBodySpec.body(any(Map.class))).thenReturn(requestBodySpec);
        when(requestBodySpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.body(any(ParameterizedTypeReference.class))).thenReturn(Map.of(
                "id", "order_INR49950",
                "amount", 49950L,
                "currency", "INR",
                "status", "created"
        ));

        RazorpayGateway.RazorpayOrderResult result = gateway.createOrder(
                new BigDecimal("499.50"),
                "INR",
                "RES-002",
                Map.of("reservationId", "RES-002")
        );

        ArgumentCaptor<Map<String, Object>> bodyCaptor = ArgumentCaptor.forClass(Map.class);
        verify(requestBodySpec).body(bodyCaptor.capture());

        assertEquals(49950L, bodyCaptor.getValue().get("amount"));
        assertEquals(new BigDecimal("499.50"), result.amount());
    }

    @Test
    void createOrder_rejectsInvalidOrSubPaiseAmounts() {
        assertThrows(InvalidBookingRequestException.class,
                () -> gateway.createOrder(null, "INR", "R1", Map.of()));
        assertThrows(InvalidBookingRequestException.class,
                () -> gateway.createOrder(BigDecimal.ZERO, "INR", "R1", Map.of()));
        assertThrows(InvalidBookingRequestException.class,
                () -> gateway.createOrder(new BigDecimal("-10.00"), "INR", "R1", Map.of()));
        assertThrows(InvalidBookingRequestException.class,
                () -> gateway.createOrder(new BigDecimal("499.123"), "INR", "R1", Map.of()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void refundPayment_convertsRupeesToPaiseAtExternalBoundary() {
        when(restClient.post()).thenReturn(requestBodyUriSpec);
        when(requestBodyUriSpec.uri("/payments/{paymentId}/refund", "pay_499")).thenReturn(requestBodySpec);
        when(requestBodySpec.header(anyString(), anyString())).thenReturn(requestBodySpec);
        when(requestBodySpec.contentType(MediaType.APPLICATION_JSON)).thenReturn(requestBodySpec);
        when(requestBodySpec.body(any(Map.class))).thenReturn(requestBodySpec);
        when(requestBodySpec.retrieve()).thenReturn(responseSpec);
        when(responseSpec.body(any(ParameterizedTypeReference.class))).thenReturn(Map.of(
                "id", "rfnd_499",
                "status", "processed"
        ));

        RazorpayGateway.RazorpayRefundResult refund = gateway.refundPayment(
                "pay_499",
                new BigDecimal("499.00"),
                "Reservation expired"
        );

        ArgumentCaptor<Map<String, Object>> bodyCaptor = ArgumentCaptor.forClass(Map.class);
        verify(requestBodySpec).body(bodyCaptor.capture());

        assertEquals(49900L, bodyCaptor.getValue().get("amount"));
        assertEquals("rfnd_499", refund.refundId());
        assertEquals("processed", refund.status());
    }
}
