package com.peakpass.enums;

public enum PaymentStatus {
    CREATED,
    AUTHORIZED,
    CAPTURED,
    FAILED,
    REFUND_PENDING,
    REFUNDED,
    REFUND_REQUIRED;

    public boolean canTransitionTo(PaymentStatus target) {
        if (this == target) {
            return true;
        }
        return switch (this) {
            case CREATED -> target == AUTHORIZED || target == CAPTURED || target == FAILED
                    || target == REFUND_PENDING || target == REFUNDED || target == REFUND_REQUIRED;
            case AUTHORIZED -> target == CAPTURED || target == FAILED
                    || target == REFUND_PENDING || target == REFUNDED || target == REFUND_REQUIRED;
            case CAPTURED -> target == REFUND_PENDING || target == REFUNDED || target == REFUND_REQUIRED;
            case REFUND_PENDING -> target == REFUNDED || target == REFUND_REQUIRED;
            case REFUND_REQUIRED -> target == REFUND_PENDING || target == REFUNDED;
            case FAILED, REFUNDED -> false;
        };
    }
}
