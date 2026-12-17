package com.web.sms.service;

import com.sun.net.httpserver.HttpServer;
import com.web.sms.dto.request.RazorpayVerificationRequest;
import com.web.sms.entity.Fee;
import com.web.sms.entity.Payment;
import com.web.sms.entity.Student;
import com.web.sms.enums.PaymentStatus;
import com.web.sms.exception.BadRequestException;
import com.web.sms.repository.BusInchargeAssignmentRepository;
import com.web.sms.repository.FeeRepository;
import com.web.sms.repository.PaymentRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RazorpayPaymentServiceTest {
    private static final String TEST_KEY = "local-razorpay-api-test-secret";
    private static final String ORDER = "order_test";
    private static final String TRANSACTION = "pay_test";
    private HttpServer gateway;
    private FeeRepository fees;
    private PaymentRepository payments;
    private FeeService ledger;
    private Fee fee;
    private Payment payment;
    private RazorpayPaymentService service;
    private final AtomicInteger captures = new AtomicInteger();

    @BeforeEach
    void setup() throws Exception {
        gateway = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fees = mock(FeeRepository.class);
        payments = mock(PaymentRepository.class);
        ledger = mock(FeeService.class);
        var student = new Student();
        student.setId(42L);
        fee = new Fee();
        fee.setId(7L);
        fee.setTotalAmount(2000L);
        fee.setPaidAmount(1200L);
        var year = new com.web.sms.entity.AcademicYear();
        fee.setAcademicYear(year);
        fee.setAllocation(new com.web.sms.entity.TransportAllocation());
        payment = new Payment();
        payment.setOrderId(ORDER);
        payment.setFee(fee);
        payment.setStudent(student);
        payment.setAmount(1000L);
        payment.setGatewayName("RAZORPAY");
        payment.setStatus(PaymentStatus.CANCELLED);
        when(payments.findFeeIdByOrderId(ORDER)).thenReturn(Optional.of(fee.getId()));
        when(fees.findByIdForUpdate(fee.getId())).thenReturn(Optional.of(fee));
        when(payments.findByOrderIdForUpdate(ORDER)).thenReturn(Optional.of(payment));
        gateway.start();
        service = new RazorpayPaymentService(fees, payments, ledger, mock(BusInchargeAssignmentRepository.class),
                new ObjectMapper(), "http://127.0.0.1:" + gateway.getAddress().getPort(),
                "test-key", TEST_KEY, "test-webhook-secret", 1000, 1000);
    }

    @AfterEach
    void stopGateway() {
        if (gateway != null) gateway.stop(0);
    }

    @Test
    void verifiesCurrentBalanceBeforeCapturingAnAuthorizedPayment() throws Exception {
        respond("/v1/payments/" + TRANSACTION, gatewayPayment("authorized", 0));
        respond("/v1/payments/" + TRANSACTION + "/capture", gatewayPayment("captured", 0));

        var error = assertThrows(BadRequestException.class, () -> service.verifyCheckout(42L, signedCheckout()));
        assertTrue(error.getMessage().contains("remaining balance"));
        assertEquals(0, captures.get());
        verifyNoInteractions(ledger);
        var locks = inOrder(fees, payments);
        locks.verify(fees).findByIdForUpdate(fee.getId());
        locks.verify(payments).findByOrderIdForUpdate(ORDER);
    }

    @Test
    void reconcilesAFullRefundFromTheGatewayWithoutAttemptingCapture() {
        payment.setStatus(PaymentStatus.RECONCILIATION_REQUIRED);
        payment.setTransactionId(TRANSACTION);
        respond("/v1/orders/" + ORDER + "/payments", "{\"items\":[" + gatewayPayment("refunded", 100000) + "]}");

        service.reconcileOrder(ORDER);

        verify(ledger).recordUncreditedRefund(eq(payment), eq(TRANSACTION), anyString(), eq("RAZORPAY_RECONCILIATION"));
        assertEquals(0, captures.get());
    }

    private RazorpayVerificationRequest signedCheckout() throws Exception {
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(TEST_KEY.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        var request = new RazorpayVerificationRequest();
        request.setRazorpayOrderId(ORDER);
        request.setRazorpayPaymentId(TRANSACTION);
        request.setRazorpaySignature(HexFormat.of().formatHex(
                mac.doFinal((ORDER + "|" + TRANSACTION).getBytes(StandardCharsets.UTF_8))));
        return request;
    }

    private String gatewayPayment(String status, long refundedPaise) {
        return """
                {"id":"%s","order_id":"%s","amount":100000,"currency":"INR","status":"%s","amount_refunded":%d}
                """.formatted(TRANSACTION, ORDER, status, refundedPaise);
    }

    private void respond(String path, String payload) {
        gateway.createContext(path, exchange -> {
            try (exchange) {
                if ("POST".equals(exchange.getRequestMethod())) captures.incrementAndGet();
                byte[] body = payload.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
    }
}
