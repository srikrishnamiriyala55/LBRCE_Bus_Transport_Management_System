package com.web.sms.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.web.sms.dto.request.PaymentRequest;
import com.web.sms.dto.request.PaymentAttemptUpdateRequest;
import com.web.sms.dto.request.RazorpayVerificationRequest;
import com.web.sms.dto.response.PaymentResponse;
import com.web.sms.dto.response.RazorpayOrderResponse;
import com.web.sms.entity.Fee;
import com.web.sms.entity.Payment;
import com.web.sms.entity.Student;
import com.web.sms.enums.PaymentStatus;
import com.web.sms.enums.Role;
import com.web.sms.exception.BadRequestException;
import com.web.sms.exception.ForbiddenException;
import com.web.sms.exception.ResourceNotFoundException;
import com.web.sms.repository.FeeRepository;
import com.web.sms.repository.PaymentRepository;
import com.web.sms.repository.BusInchargeAssignmentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

@Service
public class RazorpayPaymentService {
    @org.springframework.beans.factory.annotation.Autowired
    private TransportReadService reads;
    private static final String CURRENCY = "INR";
    private record LockedOrder(Fee fee, Payment payment) {}
    private final FeeRepository feeRepository;
    private final PaymentRepository paymentRepository;
    private final FeeService feeService;
    private final BusInchargeAssignmentRepository busInchargeAssignmentRepository;
    private final ObjectMapper objectMapper;
    private final RestClient razorpayClient;
    private final String keyId;
    private final String keySecret;
    private final String webhookSecret;

    public RazorpayPaymentService(FeeRepository feeRepository,
                                  PaymentRepository paymentRepository,
                                  FeeService feeService,
                                  BusInchargeAssignmentRepository busInchargeAssignmentRepository,
                                  ObjectMapper objectMapper,
                                  @Value("${razorpay.base-url}") String baseUrl,
                                  @Value("${razorpay.key-id}") String keyId,
                                  @Value("${razorpay.key-secret}") String keySecret,
                                  @Value("${razorpay.webhook-secret}") String webhookSecret,
                                  @Value("${btms.http.connect-timeout-ms:4000}") int connectMs,
                                  @Value("${btms.http.read-timeout-ms:10000}") int readMs) {
        this.feeRepository = feeRepository;
        this.paymentRepository = paymentRepository;
        this.feeService = feeService;
        this.busInchargeAssignmentRepository = busInchargeAssignmentRepository;
        this.objectMapper = objectMapper;
        this.keyId = keyId;
        this.keySecret = keySecret;
        this.webhookSecret = webhookSecret;
        this.razorpayClient = com.web.sms.config.OutboundHttpClients.create(baseUrl,connectMs,readMs);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, noRollbackFor = BadRequestException.class)
    public RazorpayOrderResponse createOrder(Long studentId, PaymentRequest request) {
        requireApiCredentials();
        Fee fee = feeRepository.findByIdForUpdate(request.getFeeId())
                .orElseThrow(() -> new ResourceNotFoundException("Fee record not found"));
        if (!fee.getStudent().getId().equals(studentId)) throw new ForbiddenException("Unauthorized fee payment attempt");
        return createOrReuseOrder(fee, request.getAmount());
    }

    private RazorpayOrderResponse createNewOrder(Fee fee, Long amount) {
        long amountPaise = toPaise(amount);
        String receipt = "BTMS_" + fee.getId() + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        JsonNode order;
        try {
            order = razorpayClient.post().uri("/v1/orders")
                    .headers(headers -> headers.setBasicAuth(keyId, keySecret))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "amount", amountPaise,
                            "currency", CURRENCY,
                            "receipt", receipt,
                            "notes", Map.of(
                                    "fee_id", String.valueOf(fee.getId()),
                                    "student_roll_number", fee.getStudent().getRollNumber(),
                                    "academic_year", fee.getAcademicYear().getYearName())))
                    .retrieve().body(JsonNode.class);
        } catch (RestClientException exception) {
            recordOrderCreationFailure(fee, amount, "RAZORPAY_ORDER_ERROR", exception.getMessage());
            throw new BadRequestException("Unable to create the Razorpay order. Please try again shortly");
        }
        if (order == null || !StringUtils.hasText(order.path("id").asText())) {
            recordOrderCreationFailure(fee, amount, "INVALID_ORDER_RESPONSE", order == null ? "Empty Razorpay response" : order.toString());
            throw new BadRequestException("Razorpay did not return a valid order");
        }

        Payment payment = new Payment();
        payment.setFee(fee);
        payment.setStudent(fee.getStudent());
        payment.setAmount(amount); // Persist rupees only.
        payment.setOrderId(order.path("id").asText());
        payment.setStatus(PaymentStatus.INITIATED);
        payment.setGatewayName("RAZORPAY");
        payment.setGatewayResponse(order.toString());
        payment.setCreatedAt(LocalDateTime.now());
        payment.setUpdatedAt(LocalDateTime.now());
        return checkoutResponse(paymentRepository.save(payment), fee.getStudent(), fee);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED, noRollbackFor = BadRequestException.class)
    public RazorpayOrderResponse createStaffOrder(Long actorId, Role role, PaymentRequest request) {
        requireApiCredentials();
        if (role != Role.ADMIN && role != Role.INCHARGE) throw new ForbiddenException("Staff payment access is required");
        Fee fee = feeRepository.findByIdForUpdate(request.getFeeId())
                .orElseThrow(() -> new ResourceNotFoundException("Fee record not found"));
        requireStaffFeeAccess(actorId, role, fee);
        return createOrReuseOrder(fee, request.getAmount());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PaymentResponse recordStudentAttempt(Long studentId, PaymentAttemptUpdateRequest request) {
        Payment payment = requireOrder(request.getOrderId()).payment();
        if (!payment.getStudent().getId().equals(studentId)) throw new ForbiddenException("Unauthorized payment update attempt");
        return recordAttemptOutcome(payment, request);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PaymentResponse recordStaffAttempt(Long actorId, Role role, PaymentAttemptUpdateRequest request) {
        if (role != Role.ADMIN && role != Role.INCHARGE) throw new ForbiddenException("Staff payment access is required");
        LockedOrder order = requireOrder(request.getOrderId());
        requireStaffFeeAccess(actorId, role, order.fee());
        return recordAttemptOutcome(order.payment(), request);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PaymentResponse verifyCheckout(Long studentId, RazorpayVerificationRequest request) {
        requireApiCredentials();
        LockedOrder order = requireOrder(request.getRazorpayOrderId());
        Payment payment = order.payment();
        if (!payment.getStudent().getId().equals(studentId)) throw new ForbiddenException("Unauthorized payment verification attempt");
        return verifyPayment(order, request);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PaymentResponse verifyStaffCheckout(Long actorId, Role role, RazorpayVerificationRequest request) {
        requireApiCredentials();
        if (role != Role.ADMIN && role != Role.INCHARGE) throw new ForbiddenException("Staff payment access is required");
        LockedOrder order = requireOrder(request.getRazorpayOrderId());
        requireStaffFeeAccess(actorId, role, order.fee());
        return verifyPayment(order, request);
    }

    private LockedOrder requireOrder(String orderId) {
        Long feeId = paymentRepository.findFeeIdByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment order not found"));
        return lockOrder(orderId, feeId);
    }

    private LockedOrder lockOrder(String orderId, Long feeId) {
        Fee fee = feeRepository.findByIdForUpdate(feeId)
                .orElseThrow(() -> new ResourceNotFoundException("Fee record not found"));
        Payment payment = paymentRepository.findByOrderIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment order not found"));
        return new LockedOrder(fee, payment);
    }

    private RazorpayOrderResponse createOrReuseOrder(Fee fee, Long amount) {
        if ("GRADUATED".equalsIgnoreCase(fee.getStudent().getStatus()) && fee.getAcademicYear() != null
                && fee.getAcademicYear().isActive()) {
            throw new BadRequestException("Graduates can pay fees from previous academic years");
        }
        validateAmount(fee, amount);
        if (paymentRepository.existsByFeeIdAndStatus(fee.getId(), PaymentStatus.RECONCILIATION_REQUIRED)) {
            throw new BadRequestException("An earlier payment for this fee is awaiting reconciliation");
        }
        var existing = paymentRepository.findFirstByFeeIdAndStatusOrderByCreatedAtDesc(fee.getId(), PaymentStatus.INITIATED);
        if (existing.isPresent()) {
            Payment previous = existing.get();
            if (previous.getAmount().equals(amount)) return checkoutResponse(previous, fee.getStudent(), fee);
            throw new BadRequestException("A payment of ₹" + previous.getAmount()
                    + " is already in progress for this fee. Complete that payment before choosing a different amount");
        }
        return createNewOrder(fee, amount);
    }

    private PaymentResponse verifyPayment(LockedOrder order, RazorpayVerificationRequest request) {
        Payment payment = order.payment();
        String signedPayload = payment.getOrderId() + "|" + request.getRazorpayPaymentId();
        if (!verifyHmac(signedPayload, request.getRazorpaySignature(), keySecret)) {
            throw new BadRequestException("Payment signature verification failed");
        }
        if (payment.getStatus().hasConfirmedCapture()) return PaymentResponse.fromPayment(payment);

        JsonNode gatewayPayment = fetchPayment(request.getRazorpayPaymentId());
        verifyGatewayPayment(payment, gatewayPayment, request.getRazorpayPaymentId());
        if ("authorized".equalsIgnoreCase(gatewayPayment.path("status").asText())) {
            validateAmount(order.fee(), payment.getAmount());
            gatewayPayment = capturePayment(request.getRazorpayPaymentId(), toPaise(payment.getAmount()));
            verifyGatewayPayment(payment, gatewayPayment, request.getRazorpayPaymentId());
        }
        postGatewayOutcome(order, gatewayPayment, gatewayPayment.toString(), "RAZORPAY_VERIFICATION");
        return PaymentResponse.fromPayment(payment);
    }

    private void requireStaffFeeAccess(Long actorId, Role role, Fee fee) {
        if (role == Role.ADMIN) return;
        if (!reads.canManageFee(fee.getId(), actorId)) {
            throw new ForbiddenException("This fee does not belong to a bus you managed in that academic year");
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void processWebhook(String rawBody, String signature) {
        if (!StringUtils.hasText(webhookSecret)) throw new IllegalStateException("Razorpay webhook secret is not configured");
        if (!verifyHmac(rawBody, signature, webhookSecret)) throw new ForbiddenException("Invalid Razorpay webhook signature");
        JsonNode event;
        try {
            event = objectMapper.readTree(rawBody);
        } catch (tools.jackson.core.JacksonException exception) {
            throw new BadRequestException("Invalid Razorpay webhook payload");
        }
        String eventType = event.path("event").asText();
        boolean captureEvent = "payment.captured".equals(eventType) || "order.paid".equals(eventType);
        if (!captureEvent && !"payment.failed".equals(eventType)) return;
        JsonNode gatewayPayment = event.path("payload").path("payment").path("entity");
        String orderId = gatewayPayment.path("order_id").asText();
        if (!StringUtils.hasText(orderId)) return;
        Long feeId = paymentRepository.findFeeIdByOrderId(orderId).orElse(null);
        if (feeId == null) return; // Ignore unrelated Razorpay account traffic.
        LockedOrder order = lockOrder(orderId, feeId);
        Payment payment = order.payment();
        if (payment.getStatus().hasConfirmedCapture()) return;
        verifyGatewayPayment(payment, gatewayPayment, gatewayPayment.path("id").asText());
        if (captureEvent) postGatewayOutcome(order, gatewayPayment, rawBody, "RAZORPAY_WEBHOOK");
        else markFailed(payment, rawBody, gatewayPayment);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PaymentResponse reconcileOrder(String orderId) {
        requireApiCredentials();
        LockedOrder order = requireOrder(orderId);
        Payment payment = order.payment();
        if (!"RAZORPAY".equals(payment.getGatewayName()) || "ORDER_CREATION".equals(payment.getEventSource())) {
            throw new BadRequestException("This record has no Razorpay order to reconcile");
        }
        if (payment.getStatus() == PaymentStatus.SUCCESS || payment.getStatus() == PaymentStatus.REFUNDED) {
            return PaymentResponse.fromPayment(payment);
        }

        JsonNode payments;
        try {
            payments = razorpayClient.get().uri("/v1/orders/{id}/payments", orderId)
                    .headers(headers -> headers.setBasicAuth(keyId, keySecret))
                    .retrieve().body(JsonNode.class);
        } catch (RestClientException exception) {
            throw new BadRequestException("Unable to retrieve payments for this Razorpay order");
        }
        JsonNode gatewayPayment = null;
        if (payments != null) {
            for (JsonNode candidate : payments.path("items")) {
                String status = candidate.path("status").asText();
                if (!"captured".equals(status) && !"refunded".equals(status)) continue;
                String candidateId = candidate.path("id").asText();
                if (payment.getStatus() == PaymentStatus.RECONCILIATION_REQUIRED
                        && !candidateId.equals(payment.getTransactionId())) continue;
                verifyGatewayPayment(payment, candidate, candidateId);
                if (gatewayPayment != null) throw new BadRequestException("Multiple settled payments require review in Razorpay");
                gatewayPayment = candidate;
            }
        }
        if (gatewayPayment == null) throw new BadRequestException("Razorpay has no captured or refunded payment for this order");
        postGatewayOutcome(order, gatewayPayment, gatewayPayment.toString(), "RAZORPAY_RECONCILIATION");
        return PaymentResponse.fromPayment(payment);
    }

    private void postGatewayOutcome(LockedOrder order, JsonNode gatewayPayment, String gatewayResponse, String source) {
        String status = gatewayPayment.path("status").asText();
        String transactionId = gatewayPayment.path("id").asText();
        long refunded = gatewayPayment.path("amount_refunded").asLong(0L);
        if ("refunded".equals(status) && refunded == toPaise(order.payment().getAmount())) {
            feeService.recordUncreditedRefund(order.payment(), transactionId, gatewayResponse, source);
        } else if ("captured".equals(status)) {
            feeService.confirmCapturedPayment(order.fee(), order.payment(), transactionId, gatewayResponse, source, refunded > 0);
        } else {
            throw new BadRequestException("Payment has not been captured or fully refunded by Razorpay");
        }
    }

    private JsonNode fetchPayment(String paymentId) {
        try {
            return razorpayClient.get().uri("/v1/payments/{id}", paymentId)
                    .headers(headers -> headers.setBasicAuth(keyId, keySecret))
                    .retrieve().body(JsonNode.class);
        } catch (RestClientException exception) {
            throw new BadRequestException("Unable to verify payment status with Razorpay");
        }
    }

    private JsonNode capturePayment(String paymentId, long amountPaise) {
        try {
            JsonNode result = razorpayClient.post().uri("/v1/payments/{id}/capture", paymentId)
                    .headers(headers -> headers.setBasicAuth(keyId, keySecret))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("amount", amountPaise, "currency", CURRENCY))
                    .retrieve().body(JsonNode.class);
            if (result == null) throw new BadRequestException("Razorpay returned an empty capture response");
            return result;
        } catch (RestClientException exception) {
            throw new BadRequestException("Razorpay could not capture the payment");
        }
    }

    private void verifyGatewayPayment(Payment local, JsonNode gateway, String expectedPaymentId) {
        if (gateway == null
                || !StringUtils.hasText(expectedPaymentId)
                || !expectedPaymentId.equals(gateway.path("id").asText())
                || !local.getOrderId().equals(gateway.path("order_id").asText())
                || toPaise(local.getAmount()) != gateway.path("amount").asLong()
                || !CURRENCY.equalsIgnoreCase(gateway.path("currency").asText())) {
            throw new BadRequestException("Razorpay payment details do not match the local order");
        }
    }

    private void validateAmount(Fee fee, Long amountRupees) {
        if (fee.getAllocation() == null || fee.getAcademicYear() == null) {
            throw new BadRequestException("This fee is not linked to a valid academic-year allocation");
        }
        if (amountRupees == null || amountRupees <= 0) throw new BadRequestException("Payment amount must be greater than zero");
        long remaining = fee.getTotalAmount() - (fee.getPaidAmount() == null ? 0L : fee.getPaidAmount());
        if (remaining <= 0 || "PAID".equalsIgnoreCase(fee.getStatus())) throw new BadRequestException("This fee has already been paid in full");
        if (amountRupees > remaining) throw new BadRequestException("Payment amount cannot exceed remaining balance of ₹" + remaining);
    }

    private RazorpayOrderResponse checkoutResponse(Payment payment, Student student, Fee fee) {
        RazorpayOrderResponse response = new RazorpayOrderResponse();
        response.setKeyId(keyId);
        response.setOrderId(payment.getOrderId());
        response.setAmount(payment.getAmount());
        response.setAmountPaise(toPaise(payment.getAmount()));
        response.setCurrency(CURRENCY);
        response.setName("LBRCE Bus Transport");
        response.setDescription("Transport fee - " + fee.getAcademicYear().getYearName());
        response.setPrefillName(student.getName());
        response.setPrefillEmail(student.getEmail());
        response.setPrefillContact(student.getPhoneNumber());
        return response;
    }

    private void markFailed(Payment payment, String response, JsonNode gatewayPayment) {
        if (payment.getStatus().hasConfirmedCapture()) return;
        payment.setStatus(PaymentStatus.FAILED);
        payment.setGatewayResponse(response);
        payment.setTransactionId(gatewayPayment.path("id").asText(null));
        payment.setErrorCode(gatewayPayment.path("error_code").asText(null));
        payment.setFailureReason(gatewayPayment.path("error_description").asText("Payment failed at Razorpay"));
        payment.setEventSource("RAZORPAY_WEBHOOK");
        payment.setUpdatedAt(LocalDateTime.now());
        paymentRepository.save(payment);
    }

    private PaymentResponse recordAttemptOutcome(Payment payment, PaymentAttemptUpdateRequest request) {
        if (payment.getStatus().hasConfirmedCapture()) return PaymentResponse.fromPayment(payment);
        if (payment.getStatus() == PaymentStatus.FAILED || payment.getStatus() == PaymentStatus.CANCELLED) {
            return PaymentResponse.fromPayment(payment);
        }
        PaymentStatus status;
        try { status = PaymentStatus.valueOf(request.getStatus().trim().toUpperCase()); }
        catch (IllegalArgumentException exception) { throw new BadRequestException("Invalid payment attempt status"); }
        if (status != PaymentStatus.FAILED && status != PaymentStatus.CANCELLED) {
            throw new BadRequestException("Only failed or cancelled payment attempts can be recorded here");
        }
        payment.setStatus(status);
        if (StringUtils.hasText(request.getPaymentId())) payment.setTransactionId(request.getPaymentId().trim());
        payment.setErrorCode(StringUtils.hasText(request.getErrorCode()) ? request.getErrorCode().trim() : null);
        payment.setFailureReason(StringUtils.hasText(request.getDescription()) ? request.getDescription().trim() : null);
        payment.setEventSource("RAZORPAY_CHECKOUT");
        try {
            payment.setGatewayResponse(objectMapper.writeValueAsString(Map.of(
                    "source", "RAZORPAY_CHECKOUT",
                    "status", status.name(),
                    "errorCode", safe(request.getErrorCode()),
                    "description", safe(request.getDescription()),
                    "recordedAt", LocalDateTime.now().toString())));
        } catch (Exception exception) {
            payment.setGatewayResponse(status.name() + ": " + safe(request.getDescription()));
        }
        payment.setUpdatedAt(LocalDateTime.now());
        return PaymentResponse.fromPayment(paymentRepository.save(payment));
    }

    private void recordOrderCreationFailure(Fee fee, Long amount, String code, String details) {
        Payment payment = new Payment();
        payment.setFee(fee);
        payment.setStudent(fee.getStudent());
        payment.setAmount(amount);
        payment.setOrderId("FAILED_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase());
        payment.setStatus(PaymentStatus.FAILED);
        payment.setGatewayName("RAZORPAY");
        payment.setErrorCode(code);
        payment.setFailureReason(details == null || details.isBlank() ? "Unable to create Razorpay order" : details.substring(0, Math.min(details.length(), 1000)));
        payment.setEventSource("ORDER_CREATION");
        payment.setGatewayResponse("{\"source\":\"ORDER_CREATION\",\"code\":\"" + safe(code)
                + "\",\"description\":\"" + safe(details) + "\"}");
        payment.setCreatedAt(LocalDateTime.now());
        payment.setUpdatedAt(LocalDateTime.now());
        paymentRepository.save(payment);
    }

    private String safe(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replaceAll("[\\r\\n]", " ");
    }

    private long toPaise(Long rupees) {
        try { return Math.multiplyExact(rupees, 100L); }
        catch (ArithmeticException exception) { throw new BadRequestException("Payment amount is too large"); }
    }

    private boolean verifyHmac(String payload, String suppliedSignature, String secret) {
        if (!StringUtils.hasText(payload) || !StringUtils.hasText(suppliedSignature) || !StringUtils.hasText(secret)) return false;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8))).getBytes(StandardCharsets.US_ASCII);
            return MessageDigest.isEqual(expected, suppliedSignature.trim().toLowerCase().getBytes(StandardCharsets.US_ASCII));
        } catch (Exception exception) {
            throw new IllegalStateException("Unable to verify Razorpay signature", exception);
        }
    }

    private void requireApiCredentials() {
        if (!StringUtils.hasText(keyId) || !StringUtils.hasText(keySecret)) {
            throw new IllegalStateException("Razorpay API credentials are not configured");
        }
    }
}
