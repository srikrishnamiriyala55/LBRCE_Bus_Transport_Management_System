package com.web.sms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class PaymentAttemptUpdateRequest {
    @NotBlank(message = "Order ID is required")
    @Size(max = 255)
    private String orderId;
    @Size(max = 255)
    private String paymentId;
    @NotBlank(message = "Payment attempt status is required")
    @Size(max = 20)
    private String status;
    @Size(max = 100)
    private String errorCode;
    @Size(max = 1000)
    private String description;

    public String getOrderId() { return orderId; }
    public void setOrderId(String orderId) { this.orderId = orderId; }
    public String getPaymentId() { return paymentId; }
    public void setPaymentId(String paymentId) { this.paymentId = paymentId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getErrorCode() { return errorCode; }
    public void setErrorCode(String errorCode) { this.errorCode = errorCode; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
