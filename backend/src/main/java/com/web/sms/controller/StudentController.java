package com.web.sms.controller;

import com.web.sms.dto.request.BusApplicationRequest;
import com.web.sms.dto.request.PaymentRequest;
import com.web.sms.dto.request.PaymentAttemptUpdateRequest;
import com.web.sms.dto.request.RazorpayVerificationRequest;
import com.web.sms.dto.request.TransferRequestDto;
import com.web.sms.dto.response.*;
import com.web.sms.security.UserPrincipal;
import com.web.sms.service.*;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import com.web.sms.repository.StudentRepository;
import com.web.sms.repository.TransportAllocationRepository;
import com.web.sms.repository.PaymentRepository;
import com.web.sms.enums.EntityStatus;
import com.web.sms.exception.ResourceNotFoundException;

import java.util.List;

@RestController
@RequestMapping("/api/student")
public class StudentController {
    @org.springframework.beans.factory.annotation.Autowired
    private TransportReadService reads;

    private final StudentService studentService;
    private final BusService busService;
    private final ApplicationService applicationService;
    private final FeeService feeService;
    private final PassService passService;
    private final TransferService transferService;
    private final NotificationService notificationService;
    private final StudentRepository studentRepository;
    private final TransportAllocationRepository allocationRepository;
    private final com.web.sms.repository.AcademicYearRepository academicYearRepository;
    private final PaymentRepository paymentRepository;
    private final StudentHistoryService studentHistoryService;
    private final RazorpayPaymentService razorpayPaymentService;

    public StudentController(StudentService studentService, BusService busService,
                             ApplicationService applicationService, FeeService feeService,
                             PassService passService, TransferService transferService,
                             NotificationService notificationService, StudentRepository studentRepository,
                             TransportAllocationRepository allocationRepository,
                             com.web.sms.repository.AcademicYearRepository academicYearRepository,
                             PaymentRepository paymentRepository,
                             StudentHistoryService studentHistoryService,
                             RazorpayPaymentService razorpayPaymentService) {
        this.studentService = studentService;
        this.busService = busService;
        this.applicationService = applicationService;
        this.feeService = feeService;
        this.passService = passService;
        this.transferService = transferService;
        this.notificationService = notificationService;
        this.studentRepository = studentRepository;
        this.allocationRepository = allocationRepository;
        this.academicYearRepository = academicYearRepository;
        this.paymentRepository = paymentRepository;
        this.studentHistoryService = studentHistoryService;
        this.razorpayPaymentService = razorpayPaymentService;
    }

    private UserPrincipal getCurrentUser() {
        return (UserPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    private Pageable checked(Pageable pageable) {
        if (pageable.getPageNumber() < 0 || pageable.getPageSize() < 1 || pageable.getPageSize() > 50) {
            throw new com.web.sms.exception.BadRequestException("Page size must be between 1 and 50");
        }
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), pageable.getSort());
    }

    @GetMapping("/dashboard")
    public DashboardResponse getDashboard() {
        return studentService.getDashboard(getCurrentUser().getId());
    }

    @GetMapping("/profile")
    public StudentProfileResponse getProfile() {
        return studentService.getProfile(getCurrentUser().getId());
    }

    @GetMapping("/profile/photo") public ResponseEntity<byte[]> profilePhoto() {
        var student = studentRepository.findById(getCurrentUser().getId()).orElseThrow(() -> new ResourceNotFoundException("Student not found"));
        if (student.getPhotoData() == null || student.getPhotoData().length == 0) throw new ResourceNotFoundException("Profile photo not found");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(student.getPhotoContentType())).body(student.getPhotoData());
    }

    @GetMapping("/incharge/photo") public ResponseEntity<byte[]> inchargePhoto() {
        var activeYear = academicYearRepository.findByActiveTrue()
                .orElseThrow(() -> new ResourceNotFoundException("No active academic year configured"));
        var allocation = allocationRepository.findByStudentIdAndAcademicYearIdAndStatus(
                getCurrentUser().getId(), activeYear.getId(), EntityStatus.ACTIVE)
                .orElseThrow(() -> new ResourceNotFoundException("Assigned bus not found for the active academic year"));
        var incharge = allocation.getBus().getIncharge();
        if (incharge == null || incharge.getPhotoData() == null || incharge.getPhotoData().length == 0) throw new ResourceNotFoundException("In-Charge photo not found");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(incharge.getPhotoContentType())).body(incharge.getPhotoData());
    }

    @GetMapping("/buses")
    public List<BusResponse> getActiveBuses() {
        return busService.getAllActiveBuses();
    }

    @GetMapping("/buses/{busId}/boarding-points")
    public List<BoardingPointResponse> getBoardingPoints(@PathVariable Long busId) {
        return busService.getBoardingPointsByBusId(busId);
    }

    @PostMapping("/applications")
    public ApplicationResponse submitApplication(
            @Valid @RequestBody BusApplicationRequest req) {
        return applicationService.submitApplication(getCurrentUser().getId(), req);
    }

    @GetMapping("/applications")
    public Page<ApplicationResponse> getApplications(@RequestParam(defaultValue="false") boolean unpaged, Pageable pageable) {
        var rows=reads.applications(null,null,getCurrentUser().getId(),null,null);
        if(unpaged)return new org.springframework.data.domain.PageImpl<>(rows);
        Pageable p=checked(pageable);int start=(int)Math.min(p.getOffset(),rows.size());
        return new org.springframework.data.domain.PageImpl<>(rows.subList(start,Math.min(start+p.getPageSize(),rows.size())),p,rows.size());
    }

    @GetMapping("/fees")
    public List<FeeResponse> getFees() {
        return feeService.getStudentFees(getCurrentUser().getId());
    }

    @PostMapping("/payments/order")
    public RazorpayOrderResponse createPaymentOrder(@Valid @RequestBody PaymentRequest req) {
        return razorpayPaymentService.createOrder(getCurrentUser().getId(), req);
    }

    @PostMapping("/payments/verify")
    public PaymentResponse verifyPayment(@Valid @RequestBody RazorpayVerificationRequest req) {
        return razorpayPaymentService.verifyCheckout(getCurrentUser().getId(), req);
    }

    @PostMapping("/payments/attempt-status")
    public PaymentResponse recordPaymentAttempt(@Valid @RequestBody PaymentAttemptUpdateRequest req) {
        return razorpayPaymentService.recordStudentAttempt(getCurrentUser().getId(), req);
    }

    @GetMapping("/payments")
    public List<PaymentResponse> getPaymentHistory(@RequestParam(required = false) Long academicYearId) {
        return reads.payments(academicYearId,null,getCurrentUser().getId(),null,null,null,null,null);
    }

    @GetMapping("/pass")
    public PassResponse getPass() {
        return passService.getStudentPass(getCurrentUser().getId());
    }

    @GetMapping("/pass/photo")
    public ResponseEntity<byte[]> getPassPhoto() {
        return passService.studentPhotoResponse(getCurrentUser().getId());
    }

    @GetMapping("/pass/download")
    public ResponseEntity<byte[]> downloadPass() {
        PassResponse pass = passService.getStudentPass(getCurrentUser().getId());
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=bus-pass-" + pass.getRollNumber() + ".pdf")
                .body(passService.generatePdf(getCurrentUser().getId()));
    }

    @GetMapping("/passes/{id}") public PassResponse historicalPass(@PathVariable Long id){return passService.getPassForStudent(id,getCurrentUser().getId());}
    @GetMapping("/passes/{id}/download") public ResponseEntity<byte[]> downloadHistoricalPass(@PathVariable Long id){PassResponse pass=passService.getPassForStudent(id,getCurrentUser().getId());return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=bus-pass-"+pass.getAcademicYear()+"-"+pass.getRollNumber()+".pdf").body(passService.generatePdfForStudent(id,getCurrentUser().getId()));}

    @PostMapping("/transfers")
    public TransferResponse submitTransfer(@Valid @RequestBody TransferRequestDto req) {
        return transferService.submitTransfer(getCurrentUser().getId(), req);
    }

    @GetMapping("/transfers")
    public List<TransferResponse> getTransfers() {
        return transferService.getStudentTransfers(getCurrentUser().getId());
    }

    @GetMapping("/transfers/{id}")
    public TransferResponse getTransfer(@PathVariable Long id) {
        return transferService.getStudentTransfer(getCurrentUser().getId(), id);
    }

    @DeleteMapping("/transfers/{id}")
    public void cancelTransfer(@PathVariable Long id) {
        transferService.cancel(getCurrentUser().getId(), id);
    }

    @GetMapping("/notifications")
    public Page<NotificationResponse> getNotifications(@RequestParam(defaultValue="false") boolean unpaged, Pageable pageable) {
        return notificationService.getNotifications(getCurrentUser().getUsername(), unpaged ? Pageable.unpaged() : checked(pageable));
    }

    @PutMapping("/notifications/{id}/read")
    public void markNotificationRead(@PathVariable Long id) {
        notificationService.markAsRead(id, getCurrentUser().getUsername());
    }

    @GetMapping("/academic-years")
    public List<com.web.sms.entity.AcademicYear> academicYears() {
        return academicYearRepository.findAll();
    }

    @GetMapping("/history")
    public List<StudentYearHistoryResponse> history(){
        return studentHistoryService.history(getCurrentUser().getId());
    }
}
