package com.web.sms.enums;
public enum PaymentStatus {
    PENDING, INITIATED, SUCCESS, FAILED, CANCELLED, REFUNDED, RECONCILIATION_REQUIRED;

    public boolean hasConfirmedCapture() {
        return this == SUCCESS || this == REFUNDED || this == RECONCILIATION_REQUIRED;
    }
}
