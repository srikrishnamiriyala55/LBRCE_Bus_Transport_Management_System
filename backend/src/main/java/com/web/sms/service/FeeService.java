package com.web.sms.service;

import com.web.sms.dto.request.AdminManualPaymentRequest;
import com.web.sms.dto.response.FeeResponse;
import com.web.sms.dto.response.PaymentResponse;
import com.web.sms.entity.AcademicYear;
import com.web.sms.entity.BusPass;
import com.web.sms.entity.Fee;
import com.web.sms.entity.Payment;
import com.web.sms.entity.Student;
import com.web.sms.enums.PassStatus;
import com.web.sms.enums.PaymentStatus;
import com.web.sms.exception.BadRequestException;
import com.web.sms.exception.ResourceNotFoundException;
import com.web.sms.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class FeeService {
    @org.springframework.beans.factory.annotation.Autowired
    private TransportReadService reads;

    private final FeeRepository feeRepo;
    private final PaymentRepository paymentRepo;
    private final BusPassRepository passRepo;
    private final NotificationService notificationService;
    private final AdminRepository adminRepo;
    private final BusInchargeAssignmentRepository busInchargeAssignmentRepo;
    private final ApplicationEventPublisher eventPublisher;

    public FeeService(FeeRepository feeRepo,
                      PaymentRepository paymentRepo,
                      BusPassRepository passRepo,
                      NotificationService notificationService,
                      AdminRepository adminRepo,
                      BusInchargeAssignmentRepository busInchargeAssignmentRepo,
                      ApplicationEventPublisher eventPublisher) {
        this.feeRepo = feeRepo;
        this.paymentRepo = paymentRepo;
        this.passRepo = passRepo;
        this.notificationService = notificationService;
        this.adminRepo = adminRepo;
        this.busInchargeAssignmentRepo = busInchargeAssignmentRepo;
        this.eventPublisher = eventPublisher;
    }

    public List<FeeResponse> getStudentFees(Long studentId) {
        return reads.fees(null,null,studentId,null);
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public FeeResponse recordManualPayment(Long feeId, AdminManualPaymentRequest req, String adminId) {
        Fee fee = feeRepo.findByIdForUpdate(feeId)
                .orElseThrow(() -> new ResourceNotFoundException("Fee record not found"));
        if (fee.getAllocation() == null || fee.getAcademicYear() == null) {
            throw new BadRequestException("Manual payments require an approved academic-year bus allocation");
        }

        long paid = fee.getPaidAmount() == null ? 0L : fee.getPaidAmount();
        long remaining = fee.getTotalAmount() - paid;
        if (remaining <= 0) throw new BadRequestException("This fee has already been paid in full");
        if (req.getAmount() == null || req.getAmount() <= 0) {
            throw new BadRequestException("Payment amount must be at least ₹1");
        }
        if (req.getAmount() > remaining) {
            throw new BadRequestException("Payment amount cannot exceed remaining balance of ₹" + remaining);
        }
        requireNoOpenOnlinePayment(fee.getId());

        LocalDateTime now = LocalDateTime.now();
        String receipt = "MAN_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
        Payment payment = new Payment();
        payment.setFee(fee);
        payment.setStudent(fee.getStudent());
        payment.setAmount(req.getAmount());
        payment.setOrderId(receipt);
        payment.setTransactionId(req.getReference() == null || req.getReference().isBlank() ? receipt : req.getReference().trim());
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setGatewayName("ADMIN_MANUAL");
        payment.setEventSource("ADMIN_MANUAL");
        payment.setGatewayResponse("Recorded by " + adminId + (req.getRemarks() == null || req.getRemarks().isBlank() ? "" : ": " + req.getRemarks().trim()));
        payment.setPaidAt(now);
        payment.setCreatedAt(now);
        payment.setUpdatedAt(now);
        long newPaid = paid + req.getAmount();
        payment.recordReceiptBalance(fee.getTotalAmount(), newPaid);
        paymentRepo.save(payment);
        fee.setPaidAmount(newPaid);
        fee.setStatus(newPaid >= fee.getTotalAmount() ? "PAID" : "PARTIALLY_PAID");
        fee.setUpdatedAt(now);
        checkAndGeneratePass(fee);
        feeRepo.save(fee);

        notifyPaymentStakeholders(fee, req.getAmount(), receipt, "Manual fee payment recorded");
        publishReceipt(payment, fee);
        return FeeResponse.fromFee(fee);
    }

    void requireNoOpenOnlinePayment(Long feeId) {
        if (paymentRepo.existsByFeeIdAndStatusIn(feeId,
                List.of(PaymentStatus.INITIATED, PaymentStatus.RECONCILIATION_REQUIRED))) {
            throw new BadRequestException("Complete or reconcile the existing online payment before making another fee change");
        }
    }

    // The payment workflow acquires the fee lock before the payment lock.
    void confirmCapturedPayment(Fee fee, Payment payment, String transactionId, String gatewayResponse,
            String eventSource, boolean partiallyRefunded) {
        if (payment.getStatus() == PaymentStatus.SUCCESS || payment.getStatus() == PaymentStatus.REFUNDED) return;

        long currentPaid = fee.getPaidAmount() == null ? 0L : fee.getPaidAmount();
        long remaining = fee.getTotalAmount() - currentPaid;
        boolean requiresReview = partiallyRefunded || payment.getAmount() > remaining;
        boolean newReview = payment.getStatus() != PaymentStatus.RECONCILIATION_REQUIRED;
        LocalDateTime now = LocalDateTime.now();
        payment.setTransactionId(transactionId);
        payment.setGatewayResponse(gatewayResponse);
        payment.setEventSource(eventSource);
        if (payment.getPaidAt() == null) payment.setPaidAt(now);
        payment.setUpdatedAt(now);
        if (requiresReview) {
            payment.setStatus(PaymentStatus.RECONCILIATION_REQUIRED);
            payment.setErrorCode(partiallyRefunded ? "CAPTURE_PARTIALLY_REFUNDED" : "CAPTURE_EXCEEDS_BALANCE");
            payment.setFailureReason("Razorpay captured this payment. The transport office must reconcile it before it can be credited.");
            paymentRepo.save(payment);
            if (newReview) {
                String message = "Razorpay captured ₹" + payment.getAmount() + " for "
                        + fee.getStudent().getRollNumber() + ". Reference: " + transactionId
                        + ". The amount is awaiting reconciliation.";
                notificationService.createNotification(fee.getStudent().getRollNumber(), "Payment awaiting reconciliation", message, "PAYMENT");
                notifyActiveAdmins("Payment awaiting reconciliation", message);
            }
            return;
        }

        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setFailureReason(null);
        payment.setErrorCode(null);
        long newPaid = currentPaid + payment.getAmount();
        payment.recordReceiptBalance(fee.getTotalAmount(), newPaid);
        paymentRepo.save(payment);
        fee.setPaidAmount(newPaid);
        fee.setUpdatedAt(now);

        if (newPaid >= fee.getTotalAmount()) {
            fee.setStatus("PAID");
        } else {
            fee.setStatus("PARTIALLY_PAID");
        }

        checkAndGeneratePass(fee);
        feeRepo.save(fee);

        notifyPaymentStakeholders(fee, payment.getAmount(), payment.getOrderId(), "Online fee payment successful");
        publishReceipt(payment, fee);
    }

    void recordUncreditedRefund(Payment payment, String transactionId, String gatewayResponse, String source) {
        if (payment.getStatus() == PaymentStatus.SUCCESS || payment.getStatus() == PaymentStatus.REFUNDED) return;
        payment.setStatus(PaymentStatus.REFUNDED);
        payment.setTransactionId(transactionId);
        payment.setGatewayResponse(gatewayResponse);
        payment.setEventSource(source);
        payment.setErrorCode(null);
        payment.setFailureReason(null);
        payment.setUpdatedAt(LocalDateTime.now());
        paymentRepo.save(payment);
        String message = "Razorpay confirmed the full refund of ₹" + payment.getAmount()
                + " for reference " + transactionId + ". The fee balance was not changed.";
        notificationService.createNotification(payment.getStudent().getRollNumber(), "Payment refund confirmed", message, "PAYMENT");
        notifyActiveAdmins("Payment refund confirmed", message);
    }

    private void publishReceipt(Payment payment, Fee fee) {
        var allocation = fee.getAllocation();
        String busNumber = allocation == null ? null
                : allocation.getBusNumberSnapshot() != null ? allocation.getBusNumberSnapshot()
                : allocation.getBus() == null ? null : allocation.getBus().getBusNumber();
        String boardingPoint = allocation == null ? null
                : allocation.getBoardingPointSnapshot() != null ? allocation.getBoardingPointSnapshot()
                : allocation.getBoardingPoint() == null ? null : allocation.getBoardingPoint().getStationName();
        long totalPaid = fee.getPaidAmount() == null ? 0L : fee.getPaidAmount();
        long totalFee = fee.getTotalAmount() == null ? 0L : fee.getTotalAmount();
        eventPublisher.publishEvent(new PaymentReceiptEvent(
                fee.getStudent().getEmail(), fee.getStudent().getName(), fee.getStudent().getRollNumber(),
                fee.getAcademicYear() == null ? null : fee.getAcademicYear().getYearName(), busNumber, boardingPoint,
                payment.getStatus().name(), payment.getTransactionId(), payment.getOrderId(), payment.getGatewayName(),
                payment.getAmount(), totalFee, totalPaid, Math.max(0L, totalFee - totalPaid), fee.getStatus(),
                fee.isPassEligible(), payment.getPaidAt()));
    }

    private void notifyPaymentStakeholders(Fee fee, Long amount, String reference, String title) {
        String year = fee.getAcademicYear() == null ? "the selected academic year" : fee.getAcademicYear().getYearName();
        String student = fee.getStudent().getName() + " (" + fee.getStudent().getRollNumber() + ")";
        String message = "Payment of ₹" + amount + " for " + student + " in " + year
                + " was recorded successfully. Reference: " + reference;
        notificationService.createNotification(fee.getStudent().getRollNumber(), title, message, "PAYMENT");

        if (fee.getAllocation() != null && fee.getAllocation().getBus() != null && fee.getAcademicYear() != null) {
            busInchargeAssignmentRepo.findFirstByBusIdAndAcademicYearIdOrderByAssignedAtDesc(
                            fee.getAllocation().getBus().getId(), fee.getAcademicYear().getId())
                    .map(assignment -> assignment.getIncharge().getTeacherId())
                    .or(() -> java.util.Optional.ofNullable(fee.getAllocation().getBus().getIncharge())
                            .map(com.web.sms.entity.Incharge::getTeacherId))
                    .ifPresent(teacherId -> notificationService.createNotification(teacherId, title, message, "PAYMENT"));
        }

        notifyActiveAdmins(title, message);
    }

    private void notifyActiveAdmins(String title, String message) {
        adminRepo.findAll().stream()
                .filter(admin -> admin.getStatus() == null || "ACTIVE".equalsIgnoreCase(admin.getStatus()))
                .forEach(admin -> notificationService.createNotification(admin.getAdminId(), title, message, "PAYMENT"));
    }

    @Transactional
    public void checkAndGeneratePass(Fee fee) {
        AcademicYear year = fee.getAcademicYear();
        Student student = fee.getStudent();
        boolean eligible = year != null && year.isActive() && "ACTIVE".equalsIgnoreCase(student.getStatus())
                && fee.getAllocation() != null
                && fee.getAllocation().getStatus() == com.web.sms.enums.EntityStatus.ACTIVE
                && fee.getTotalAmount() > 0 && fee.getPaidAmount() >= fee.getTotalAmount() / 2 + fee.getTotalAmount() % 2;
        fee.setPassEligible(eligible);
        if (eligible) {

            boolean passExists = passRepo
                    .findByStudentIdAndAcademicYearIdAndStatus(student.getId(), year.getId(), PassStatus.ACTIVE)
                    .isPresent();

            if (!passExists) {
                BusPass pass = new BusPass();
                pass.setStudent(student);
                pass.setAllocation(fee.getAllocation());
                pass.setAcademicYear(year);
                pass.setPassNumber("LBRCE-PASS-" + year.getYearName().replace("-", "") + "-A" + fee.getAllocation().getId());
                pass.setVerificationToken(UUID.randomUUID().toString());
                pass.setStatus(PassStatus.ACTIVE);
                pass.setValidFrom(LocalDate.now());
                pass.setValidUntil(year.getEndDate() != null ? year.getEndDate() : LocalDate.now().plusMonths(10));
                pass.setGeneratedAt(LocalDateTime.now());
                pass.setCreatedAt(LocalDateTime.now());
                passRepo.save(pass);

                notificationService.createNotification(
                        student.getRollNumber(),
                        "Digital Bus Pass Generated",
                        "Your payment has met the 50% threshold. Digital Bus Pass has been generated.",
                        "PASS"
                );
            }
        }
    }
}
