package com.peakpass.service;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.UUID;

@Service
@Profile("benchmark")
public class SimulatedBenchmarkRazorpayGateway implements RazorpayGateway {

    @Override
    public RazorpayOrderResult createOrder(
            BigDecimal amount,
            String currency,
            String receipt,
            Map<String, String> notes
    ) {
        String fakeOrderId = "order_bench_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        BigDecimal normalized = amount.setScale(2, RoundingMode.UNNECESSARY);
        return new RazorpayOrderResult(fakeOrderId, normalized, currency, "created");
    }

    @Override
    public RazorpayRefundResult refundPayment(String razorpayPaymentId, BigDecimal amount, String reason) {
        String fakeRefundId = "rfnd_bench_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        return new RazorpayRefundResult(fakeRefundId, "processed");
    }
}
