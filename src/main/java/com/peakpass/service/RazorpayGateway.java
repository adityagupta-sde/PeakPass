package com.peakpass.service;

import java.math.BigDecimal;
import java.util.Map;

public interface RazorpayGateway {

    record RazorpayOrderResult(String orderId, BigDecimal amount, String currency, String status) {
    }

    record RazorpayRefundResult(String refundId, String status) {
    }

    RazorpayOrderResult createOrder(BigDecimal amount, String currency, String receipt, Map<String, String> notes);

    RazorpayRefundResult refundPayment(String razorpayPaymentId, BigDecimal amount, String reason);
}
