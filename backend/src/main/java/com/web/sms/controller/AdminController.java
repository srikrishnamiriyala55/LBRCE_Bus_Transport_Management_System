package com.web.sms.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.springframework.data.domain.Pageable;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.web.sms.dto.request.AdminManualPaymentRequest;
import com.web.sms.dto.request.PaymentRequest;
import com.web.sms.dto.request.PaymentAttemptUpdateRequest;
import com.web.sms.dto.request.RazorpayVerificationRequest;
import com.web.sms.dto.request.AssignInchargeRequest;
import com.web.sms.dto.request.CreateAcademicYearRequest;
import com.web.sms.dto.request.CreateBoardingPointRequest;
import com.web.sms.dto.request.CreateBusRequest;
import com.web.sms.dto.request.CreateInchargeRequest;
import com.web.sms.dto.request.CreateStudentRequest;
import com.web.sms.dto.request.ReorderBoardingPointsRequest;
import com.web.sms.dto.request.RejectStudentRequest;
import com.web.sms.dto.request.StatusUpdateRequest;
import com.web.sms.dto.request.TransportReportFilter;
import com.web.sms.dto.request.UpdateApplicationRequest;
import com.web.sms.dto.request.UpdateBoardingPointRequest;
import com.web.sms.dto.request.UpdateStudentRequest;
import com.web.sms.dto.response.ApplicationResponse;
import com.web.sms.dto.response.BoardingPointResponse;
import com.web.sms.dto.response.BusResponse;
import com.web.sms.dto.response.DashboardResponse;
import com.web.sms.dto.response.FeeResponse;
import com.web.sms.dto.response.NotificationResponse;
import com.web.sms.dto.response.PassResponse;
import com.web.sms.dto.response.PaymentResponse;
import com.web.sms.dto.response.RazorpayOrderResponse;
import com.web.sms.dto.response.StudentProfileResponse;
import com.web.sms.dto.response.TransferResponse;
import com.web.sms.dto.response.TransportReportRow;
import com.web.sms.entity.AcademicYear;
import com.web.sms.entity.Admin;
import com.web.sms.entity.AuditLog;
import com.web.sms.entity.BoardingPoints;
import com.web.sms.entity.Bus;
import com.web.sms.entity.BusApplication;
import com.web.sms.entity.Incharge;
import com.web.sms.entity.Student;
import com.web.sms.entity.TransportAllocation;
import com.web.sms.enums.ApplicationStatus;
import com.web.sms.enums.EntityStatus;
import com.web.sms.enums.TransferStatus;
import com.web.sms.enums.PaymentStatus;
import com.web.sms.exception.BadRequestException;
import com.web.sms.exception.ResourceNotFoundException;
import com.web.sms.repository.AcademicYearRepository;
import com.web.sms.repository.AdminRepository;
import com.web.sms.repository.BoardingPointsRepository;
import com.web.sms.repository.BusApplicationRepository;
import com.web.sms.repository.BusPassRepository;
import com.web.sms.repository.BusRepository;
import com.web.sms.repository.FeeRepository;
import com.web.sms.repository.InchargeRepository;
import com.web.sms.repository.NotificationRepository;
import com.web.sms.repository.PaymentRepository;
import com.web.sms.repository.StudentRepository;
import com.web.sms.repository.StudentAcademicDetailsRepository;
import com.web.sms.repository.TransferRequestRepository;
import com.web.sms.repository.TransportAllocationRepository;
import com.web.sms.security.UserPrincipal;
import com.web.sms.service.AdminService;
import com.web.sms.service.ApplicationService;
import com.web.sms.service.AuditService;
import com.web.sms.service.BusService;
import com.web.sms.service.FeeService;
import com.web.sms.service.InchargeService;
import com.web.sms.service.PassService;
import com.web.sms.service.TransferService;
import com.web.sms.service.TransportReportService;
import com.web.sms.service.StudentHistoryService;
import com.web.sms.service.RazorpayPaymentService;
import com.web.sms.service.PaymentReceiptPdfService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    @org.springframework.beans.factory.annotation.Autowired
    private com.web.sms.service.TransportReadService reads;
    @org.springframework.beans.factory.annotation.Autowired
    private com.web.sms.service.BusCapacityService capacity;
    @org.springframework.beans.factory.annotation.Autowired
    private com.web.sms.service.ProfilePhotoService photos;


    private final AdminService adminService;
    private final BusService busService;
    private final InchargeService inchargeService;
    private final ApplicationService applicationService;
    private final TransferService transferService;
    private final StudentRepository studentRepo;
    private final BusRepository busRepo;
    private final BoardingPointsRepository boardingPointsRepo;
    private final BusApplicationRepository applicationRepo;
    private final FeeRepository feeRepo;
    private final TransferRequestRepository transferRepo;
    private final AcademicYearRepository academicYearRepo;
    private final AuditService auditService;
    private final PaymentRepository paymentRepo;
    private final BusPassRepository passRepo;
    private final NotificationRepository notificationRepo;
    private final AdminRepository adminRepo;
    private final TransportAllocationRepository allocationRepo;
    private final InchargeRepository inchargeRepo;
    private final TransportReportService reportService;
    private final PassService passService;
    private final FeeService feeService;
    private final StudentAcademicDetailsRepository studentAcademicDetailsRepo;
    private final StudentHistoryService studentHistoryService;
    private final RazorpayPaymentService razorpayPaymentService;
    private final PaymentReceiptPdfService receipts;

    public AdminController(AdminService adminService,
                           BusService busService,
                           InchargeService inchargeService,
                           ApplicationService applicationService,
                           TransferService transferService,
                           StudentRepository studentRepo,
                           BusRepository busRepo,
                           BoardingPointsRepository boardingPointsRepo,
                           BusApplicationRepository applicationRepo,
                           FeeRepository feeRepo,
                           TransferRequestRepository transferRepo,
                           AcademicYearRepository academicYearRepo,
                           AuditService auditService, PaymentRepository paymentRepo,
                           BusPassRepository passRepo,
                           NotificationRepository notificationRepo, AdminRepository adminRepo,
                           TransportAllocationRepository allocationRepo,
                           InchargeRepository inchargeRepo, TransportReportService reportService,
                           PassService passService, FeeService feeService, StudentAcademicDetailsRepository studentAcademicDetailsRepo,
                           StudentHistoryService studentHistoryService,
                           RazorpayPaymentService razorpayPaymentService,
                           PaymentReceiptPdfService receipts) {
        this.adminService = adminService;
        this.busService = busService;
        this.inchargeService = inchargeService;
        this.applicationService = applicationService;
        this.transferService = transferService;
        this.studentRepo = studentRepo;
        this.busRepo = busRepo;
        this.boardingPointsRepo = boardingPointsRepo;
        this.applicationRepo = applicationRepo;
        this.feeRepo = feeRepo;
        this.transferRepo = transferRepo;
        this.academicYearRepo = academicYearRepo;
        this.auditService = auditService;
        this.paymentRepo=paymentRepo;this.passRepo=passRepo;this.notificationRepo=notificationRepo;this.adminRepo=adminRepo;
        this.allocationRepo=allocationRepo;
        this.inchargeRepo=inchargeRepo;
        this.reportService=reportService;
        this.passService=passService;
        this.feeService=feeService;
        this.studentAcademicDetailsRepo=studentAcademicDetailsRepo;
        this.studentHistoryService=studentHistoryService;
        this.razorpayPaymentService=razorpayPaymentService;
        this.receipts = receipts;
    }

    private UserPrincipal getCurrentUser() {
        return (UserPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    @GetMapping("/dashboard")
    public DashboardResponse getDashboard() {
        return adminService.getDashboard();
    }

    @GetMapping("/buses")
    public List<BusResponse> getBuses(@RequestParam(required = false) Long academicYearId) {
        return reads.buses(academicYearId == null ? reads.activeYearId() : academicYearId, false, null);
    }

    @PostMapping("/buses")
    public BusResponse createBus(@Valid @RequestBody CreateBusRequest req) {
        BusResponse r=busService.createBus(req);auditService.log(getCurrentUser().getUsername(),"ADMIN","BUS_CREATED","BUS",String.valueOf(r.getId()),null,r.getBusNumber(),null);return r;
    }

    @PutMapping("/buses/{id}")
    public BusResponse updateBus(@PathVariable Long id, @Valid @RequestBody CreateBusRequest req) {
        BusResponse r=busService.updateBus(id, req);auditService.log(getCurrentUser().getUsername(),"ADMIN","BUS_UPDATED","BUS",String.valueOf(id),null,r.getBusNumber(),null);return r;
    }

    @DeleteMapping("/buses/{id}")
    public void deleteBus(@PathVariable Long id) {
        adminService.deactivateBus(id,getCurrentUser().getUsername());
    }

    @PutMapping("/buses/{id}/incharge")
    public BusResponse assignIncharge(@PathVariable Long id,@Valid @RequestBody AssignInchargeRequest req){return adminService.assignIncharge(id,req.getInchargeId(),getCurrentUser().getUsername());}
    @DeleteMapping("/buses/{id}/incharge")
    public BusResponse unassignIncharge(@PathVariable Long id){return adminService.unassignIncharge(id,getCurrentUser().getUsername());}

    @PutMapping("/boarding-points/{id}/status") @Transactional public BoardingPointResponse boardingStatus(@PathVariable Long id,@Valid @RequestBody StatusUpdateRequest req){BoardingPoints p=boardingPointsRepo.findById(id).orElseThrow(()->new ResourceNotFoundException("Boarding point not found"));EntityStatus next=parseEntityStatus(req.getStatus());if(next!=EntityStatus.ACTIVE&&allocationRepo.countByBoardingPointIdAndStatus(id,EntityStatus.ACTIVE)>0)throw new com.web.sms.exception.BadRequestException("Cannot deactivate a boarding point used by active students");p.setStatus(next);boardingPointsRepo.save(p);auditService.log(getCurrentUser().getUsername(),"ADMIN","BOARDING_POINT_STATUS_UPDATED","BOARDING_POINT",String.valueOf(id),null,next.name(),null);return BoardingPointResponse.fromBoardingPoint(p);}

    @PutMapping("/incharges/{id}/status") @Transactional public Map<String,Object> inchargeStatus(@PathVariable Long id,@Valid @RequestBody StatusUpdateRequest req){Incharge i=inchargeService.getInchargeById(id);String next=req.getStatus().toUpperCase();if(!java.util.Set.of("ACTIVE","INACTIVE").contains(next))throw new com.web.sms.exception.BadRequestException("Status must be ACTIVE or INACTIVE");if("INACTIVE".equals(next)&&!busRepo.findByInchargeId(id).isEmpty())throw new com.web.sms.exception.BadRequestException("Unassign this In-Charge from their bus before deactivation");i.setStatus(next);inchargeRepo.save(i);auditService.log(getCurrentUser().getUsername(),"ADMIN","INCHARGE_STATUS_UPDATED","INCHARGE",String.valueOf(id),null,next,null);return Map.of("id",id,"status",next);}

    @PostMapping("/boarding-points")
    public BoardingPointResponse createBoardingPoint(@Valid @RequestBody CreateBoardingPointRequest req) {
        Bus bus = busRepo.findById(req.getBusId())
                .orElseThrow(() -> new ResourceNotFoundException("Bus not found with id: " + req.getBusId()));
        if(bus.getStatus()!=EntityStatus.ACTIVE)throw new com.web.sms.exception.BadRequestException("Boarding points can only be added to an active bus");
        String stationName;
        if (req.getExistingPointId() != null) {
            BoardingPoints source = boardingPointsRepo.findById(req.getExistingPointId())
                    .orElseThrow(() -> new ResourceNotFoundException("Selected boarding point was not found"));
            stationName = source.getStationName();
        } else {
            if (req.getStationName() == null || req.getStationName().isBlank()) {
                throw new com.web.sms.exception.BadRequestException("Select an available boarding point or enter a new point name");
            }
            stationName = req.getStationName().trim();
            boardingPointsRepo.findFirstByStationNameIgnoreCase(stationName)
                    .ifPresent(existing -> { throw new com.web.sms.exception.BadRequestException(
                            "This boarding point name already exists. Select it from the available points list"); });
        }
        if(boardingPointsRepo.existsByBusIdAndStationNameIgnoreCase(bus.getId(),stationName))throw new com.web.sms.exception.BadRequestException("This boarding point already exists for the bus");

        BoardingPoints bp = new BoardingPoints();
        bp.setBus(bus);
        bp.setStationName(stationName);
        bp.setFeeAmount(req.getFeeAmount());
        if (req.getOrderIndex() != null) {
            bp.setOrderIndex(req.getOrderIndex());
        }
        bp.setStatus(EntityStatus.ACTIVE);

        BoardingPoints saved = boardingPointsRepo.save(bp);
        auditService.log(getCurrentUser().getUsername(),"ADMIN","BOARDING_POINT_CREATED","BOARDING_POINT",String.valueOf(saved.getId()),null,saved.getStationName(),null);
        return BoardingPointResponse.fromBoardingPoint(saved);
    }

    @GetMapping("/buses/{busId}/boarding-points")
    public List<BoardingPointResponse> getBoardingPoints(@PathVariable Long busId) {
        busService.getBusById(busId); return reads.boardingPoints(busId,false);
    }

    @PutMapping("/buses/{busId}/boarding-points/order")
    @Transactional
    public List<BoardingPointResponse> reorderBoardingPoints(@PathVariable Long busId,
            @Valid @RequestBody ReorderBoardingPointsRequest req) {
        if (!busRepo.existsById(busId)) throw new ResourceNotFoundException("Bus not found");
        List<BoardingPoints> points = boardingPointsRepo.findByBusIdForUpdate(busId);
        List<Long> requestedIds = req.getBoardingPointIds();
        java.util.Set<Long> requestedSet = new java.util.HashSet<>(requestedIds);
        java.util.Set<Long> currentSet = points.stream().map(BoardingPoints::getId).collect(java.util.stream.Collectors.toSet());
        if (requestedIds.size() != requestedSet.size() || !requestedSet.equals(currentSet)) {
            throw new com.web.sms.exception.BadRequestException(
                    "The order must contain every boarding point for this bus exactly once");
        }
        Map<Long, BoardingPoints> byId = points.stream().collect(java.util.stream.Collectors.toMap(BoardingPoints::getId, point -> point));
        java.util.ArrayList<BoardingPoints> ordered = new java.util.ArrayList<>();
        for (int index = 0; index < requestedIds.size(); index++) {
            BoardingPoints point = byId.get(requestedIds.get(index));
            point.setOrderIndex(index);
            ordered.add(point);
        }
        boardingPointsRepo.saveAll(ordered);
        auditService.log(getCurrentUser().getUsername(), "ADMIN", "BOARDING_POINTS_REORDERED",
                "BUS", String.valueOf(busId), null, requestedIds.toString(), null);
        return ordered.stream().map(BoardingPointResponse::fromBoardingPoint).toList();
    }

    @GetMapping("/boarding-points")
    public List<BoardingPointResponse> getAllBoardingPoints() {
        return reads.boardingPoints(null,false);
    }

    @PutMapping("/boarding-points/{id}")
    @Transactional
    public BoardingPointResponse updateBoardingPoint(@PathVariable Long id,
                                                      @Valid @RequestBody UpdateBoardingPointRequest req) {
        BoardingPoints point = boardingPointsRepo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Boarding point not found"));
        String stationName = req.getStationName().trim();
        if (!point.getStationName().equalsIgnoreCase(stationName)
                && boardingPointsRepo.existsByBusIdAndStationNameIgnoreCase(point.getBus().getId(), stationName)) {
            throw new com.web.sms.exception.BadRequestException("This boarding point already exists for the bus");
        }
        String oldValue = point.getStationName() + " / ₹" + point.getFeeAmount();
        point.setStationName(stationName);
        point.setFeeAmount(req.getFeeAmount());
        if (req.getOrderIndex() != null) {
            point.setOrderIndex(req.getOrderIndex());
        } else {
            point.setOrderIndex(0);
        }
        BoardingPoints saved = boardingPointsRepo.save(point);
        auditService.log(getCurrentUser().getUsername(), "ADMIN", "BOARDING_POINT_UPDATED",
                "BOARDING_POINT", String.valueOf(id), oldValue,
                saved.getStationName() + " / ₹" + saved.getFeeAmount(), null);
        return BoardingPointResponse.fromBoardingPoint(saved);
    }

    @DeleteMapping("/boarding-points/{id}")
    @Transactional
    public void deleteBoardingPoint(@PathVariable Long id) {
        BoardingPoints point = boardingPointsRepo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Boarding point not found"));
        long allocations = allocationRepo.countByBoardingPointId(id);
        long applications = applicationRepo.countByBoardingPointId(id);
        long transfers = transferRepo.countByCurrentBoardingPointIdOrRequestedBoardingPointId(id, id);
        if (allocations + applications + transfers > 0) {
            throw new com.web.sms.exception.BadRequestException(
                    "Cannot delete a boarding point referenced by applications, allocations or transfers. Deactivate it instead.");
        }
        boardingPointsRepo.delete(point);
        auditService.log(getCurrentUser().getUsername(), "ADMIN", "BOARDING_POINT_DELETED",
                "BOARDING_POINT", String.valueOf(id), point.getStationName(), null, null);
    }

    @GetMapping("/incharges")
    public List<Map<String,Object>> getIncharges() {
        return reads.inchargeDirectory();
    }

    @PostMapping("/incharges")
    public Incharge createIncharge(@Valid @RequestBody CreateInchargeRequest req) {
        Incharge i=inchargeService.createIncharge(req);auditService.log(getCurrentUser().getUsername(),"ADMIN","INCHARGE_CREATED","INCHARGE",String.valueOf(i.getId()),null,i.getTeacherId(),null);return i;
    }

    @PutMapping("/incharges/{id}")
    public Incharge updateIncharge(@PathVariable Long id, @Valid @RequestBody CreateInchargeRequest req) {
        Incharge i=inchargeService.updateIncharge(id, req);auditService.log(getCurrentUser().getUsername(),"ADMIN","INCHARGE_UPDATED","INCHARGE",String.valueOf(id),null,i.getTeacherId(),null);return i;
    }
    @GetMapping("/incharges/{id}/photo")
    public ResponseEntity<byte[]> inchargePhoto(@PathVariable Long id) {
        return photos.incharge(id);
    }

    @PutMapping(value="/incharges/{id}/photo", consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    public Map<String,Boolean> uploadInchargePhoto(@PathVariable Long id, @RequestPart("photo") MultipartFile photo) {
        var image = com.web.sms.service.UploadedImage.read(photo, "In-charge photo");
        Incharge incharge = inchargeService.getInchargeById(id);
        incharge.setPhotoData(image.bytes());
        incharge.setPhotoContentType(image.contentType());
        auditService.log(getCurrentUser().getUsername(), "ADMIN", "INCHARGE_PHOTO_UPDATED", "INCHARGE",
                String.valueOf(id), null, incharge.getTeacherId(), null);
        return Map.of("photoAvailable", true);
    }

    @GetMapping({"/students", "/students/all"})
    public ResponseEntity<List<StudentProfileResponse>> getStudents(@RequestParam(required = false) String search,
                                                    @RequestParam(required = false) String branch,
                                                    @RequestParam(required = false) Long academicYearId, @RequestParam(required=false) Integer studyYear,
                                                    @RequestParam(required=false) Long offset) {
        Long selected = academicYearId != null ? academicYearId : reads.activeYearId();
        return RecordChunk.response(reads.studentChunk(search,branch,selected,studyYear,offset),offset);
    }

    @PostMapping(value="/students",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public StudentProfileResponse createStudent(@Valid @RequestPart("student") CreateStudentRequest req,@RequestPart("photo") MultipartFile photo) {
        return adminService.createStudent(req,photo);
    }

    @PutMapping(value="/students/{id}",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public StudentProfileResponse updateStudent(@PathVariable Long id,@Valid @RequestPart("student") UpdateStudentRequest req,@RequestPart(value="photo",required=false) MultipartFile photo){return adminService.updateStudent(id,req,photo,getCurrentUser().getUsername());}

    @DeleteMapping("/students/{id}")
    public void archiveStudent(@PathVariable Long id, @RequestBody(required = false) Map<String, String> body) {
        adminService.archiveStudent(id, body == null ? null : body.get("confirmation"), getCurrentUser().getUsername());
    }

    @PutMapping("/students/{id}/status")
    public StudentProfileResponse updateStudentStatus(@PathVariable Long id, @Valid @RequestBody StatusUpdateRequest req) {
        return adminService.updateStudentStatus(id, req.getStatus(), req.getConfirmation(), getCurrentUser().getUsername());
    }

    @GetMapping("/students/{id}/photo")
    public ResponseEntity<byte[]> getStudentPhoto(@PathVariable Long id) {
        return photos.student(id);
    }

    @GetMapping("/students/{id}/academic-history")
    public List<Map<String, Object>> studentAcademicHistory(@PathVariable Long id) {
        if (!studentRepo.existsById(id)) throw new ResourceNotFoundException("Student not found");
        return studentAcademicDetailsRepo.findByStudentIdOrderByAcademicYearStartDateDesc(id).stream().map(d -> Map.<String, Object>of(
                "id", d.getId(), "academicYearId", d.getAcademicYear().getId(), "academicYear", d.getAcademicYear().getYearName(),
                "branch", d.getBranch(), "year", d.getYear(), "semester", d.getSemester(), "status", d.getStatus())).toList();
    }

    @PutMapping("/academic-years/{academicYearId}/students/{studentId}")
    public StudentProfileResponse setStudentAcademicDetails(@PathVariable Long academicYearId, @PathVariable Long studentId,
                                                             @Valid @RequestBody com.web.sms.dto.request.StudentAcademicDetailsRequest request) {
        return adminService.setStudentAcademicDetails(studentId, academicYearId, request, getCurrentUser().getUsername());
    }

    @GetMapping({"/applications", "/applications/all"})
    public ResponseEntity<List<ApplicationResponse>> getApplications(@RequestParam(required = false) String search,
                                                     @RequestParam(required = false) ApplicationStatus status,
                                                     @RequestParam(required = false) Long academicYearId, @RequestParam(required=false) String branch,
                                                     @RequestParam(required=false) Integer studyYear, @RequestParam(required=false) Long offset) {
        return RecordChunk.response(reads.applicationChunk(academicYearId,null,status==null?null:status.name(),search,branch,studyYear,null,offset),offset);
    }

    private String safe(String value) { return value == null ? "" : value; }

    @GetMapping("/applications/summary")
    public Map<String, Long> applicationSummary(@RequestParam(required = false) Long academicYearId) {
        return reads.applicationSummary(academicYearId,null);
    }

    @PutMapping("/applications/{id}/approve")
    public ApplicationResponse approveApplication(@PathVariable Long id) {
        return applicationService.approveApplication(id, getCurrentUser().getUsername());
    }

    @PutMapping("/applications/{id}/reject")
    public ApplicationResponse rejectApplication(@PathVariable Long id, @Valid @RequestBody RejectStudentRequest request) {
        return applicationService.rejectApplication(id, request.remarks().strip(), request.confirmation(),
                getCurrentUser().getUsername(), null);
    }
    @PutMapping("/applications/{id}") public ApplicationResponse updateApplication(@PathVariable Long id,@Valid @RequestBody UpdateApplicationRequest req){return applicationService.updateApplication(id,req,getCurrentUser().getUsername());}

    @GetMapping("/applications/{id}/student-details")
    public StudentProfileResponse getApplicationStudentDetails(@PathVariable Long id) {
        BusApplication app = applicationRepo.findById(id).orElseThrow(() -> new ResourceNotFoundException("Application not found"));
        return studentAcademicDetailsRepo.findByStudentIdAndAcademicYearId(app.getStudent().getId(),app.getAcademicYear().getId())
                .map(details -> StudentProfileResponse.fromStudent(app.getStudent(),details))
                .orElseGet(() -> StudentProfileResponse.fromStudent(app.getStudent()));
    }

    @GetMapping("/applications/{id}/student-photo")
    public ResponseEntity<byte[]> getApplicationStudentPhoto(@PathVariable Long id) {
        BusApplication app = applicationRepo.findById(id).orElseThrow(() -> new ResourceNotFoundException("Application not found"));
        return photos.student(app.getStudent().getId());
    }

    @GetMapping("/applications/{id}/college-id")
    public ResponseEntity<byte[]> getApplicationCollegeId(@PathVariable Long id) {
        return photos.collegeIdForApplication(id, getCurrentUser());
    }

    @GetMapping({"/fees", "/fees/all"})
    public List<FeeResponse> getFees(@RequestParam(required = false) String search, @RequestParam(required = false) Long academicYearId, @RequestParam(required=false) String branch, @RequestParam(required=false) Integer studyYear) {
        return reads.fees(academicYearId,null,null,search,branch,studyYear);
    }

    @PostMapping("/fees/{id}/manual-payment")
    public FeeResponse recordManualPayment(@PathVariable Long id, @Valid @RequestBody AdminManualPaymentRequest req) {
        FeeResponse result = feeService.recordManualPayment(id, req, getCurrentUser().getUsername());
        auditService.log(getCurrentUser().getUsername(), "ADMIN", "MANUAL_PAYMENT_RECORDED", "FEE",
                String.valueOf(id), null, String.valueOf(req.getAmount()), req.getRemarks());
        return result;
    }

    @PostMapping("/payments/order")
    public RazorpayOrderResponse createPaymentOrder(@Valid @RequestBody PaymentRequest req) {
        return razorpayPaymentService.createStaffOrder(getCurrentUser().getId(), getCurrentUser().getRole(), req);
    }

    @PostMapping("/payments/verify")
    public PaymentResponse verifyPayment(@Valid @RequestBody RazorpayVerificationRequest req) {
        return razorpayPaymentService.verifyStaffCheckout(getCurrentUser().getId(), getCurrentUser().getRole(), req);
    }
    @PostMapping("/payments/attempt-status")
    public PaymentResponse recordPaymentAttempt(@Valid @RequestBody PaymentAttemptUpdateRequest req) {
        return razorpayPaymentService.recordStaffAttempt(getCurrentUser().getId(), getCurrentUser().getRole(), req);
    }

    @GetMapping({"/transfers", "/transfers/all"})
    public List<TransferResponse> getTransfers(@RequestParam(required = false) String status, @RequestParam(required = false) Long academicYearId, @RequestParam(required=false) String branch, @RequestParam(required=false) Integer studyYear) {
        if(status!=null&&!status.isBlank()){try{TransferStatus.valueOf(status.trim().toUpperCase(java.util.Locale.ROOT));}catch(IllegalArgumentException e){throw new BadRequestException("Invalid transfer status");}}
        return reads.transfers(academicYearId,null,null,status==null||status.isBlank()?null:status.trim().toUpperCase(java.util.Locale.ROOT),branch,studyYear);
    }
    @GetMapping("/transfers/summary")
    public Map<String, Long> transferSummary() {
        return Map.of(
                "total", transferRepo.count(),
                "accepted", transferRepo.countByStatus(TransferStatus.TRANSFER_COMPLETED),
                "rejected", transferRepo.countByStatusIn(List.of(
                        TransferStatus.OLD_INCHARGE_REJECTED, TransferStatus.NEW_INCHARGE_REJECTED,
                        TransferStatus.ADMIN_REJECTED)));
    }
    @PostMapping("/transfers/{id}/approve") public TransferResponse approveTransfer(@PathVariable Long id){return transferService.approveByAdmin(id,getCurrentUser().getUsername());}

    @PostMapping("/transfers/{id}/reject")
    public TransferResponse rejectTransfer(@PathVariable Long id, @Valid @RequestBody RejectStudentRequest request) {
        return transferService.rejectByAdmin(id, getCurrentUser().getUsername(), request.remarks().strip(), request.confirmation());
    }

    @PostMapping("/payments/{orderId}/reconcile")
    public PaymentResponse reconcilePayment(@PathVariable String orderId) {
        return razorpayPaymentService.reconcileOrder(orderId);
    }

    @GetMapping("/payments/{paymentId}/receipt")
    public ResponseEntity<byte[]> downloadPaymentReceipt(@PathVariable Long paymentId) {
        byte[] pdf = receipts.downloadForAdmin(paymentId);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=fee-receipt-BTMS-" + paymentId + ".pdf")
                .body(pdf);
    }

    @GetMapping("/payments")
    public List<PaymentResponse> payments(@RequestParam(required = false) Long academicYearId,
                                          @RequestParam(required = false) LocalDate fromDate,
                                          @RequestParam(required = false) LocalDate toDate,
                                          @RequestParam(required = false) String status,
                                          @RequestParam(required = false) String mode,
                                          @RequestParam(required = false) String search) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BadRequestException("From date must not be after To date");
        }
        if ((fromDate != null && fromDate.isAfter(LocalDate.now())) || (toDate != null && toDate.isAfter(LocalDate.now()))) {
            throw new BadRequestException("Payment report dates cannot be in the future");
        }
        PaymentStatus paymentStatus = null;
        if (status != null && !status.isBlank()) {
            try { paymentStatus = PaymentStatus.valueOf(status.trim().toUpperCase()); }
            catch (IllegalArgumentException exception) { throw new BadRequestException("Invalid payment status"); }
        }
        String normalizedMode = mode == null || mode.isBlank() ? null : mode.trim().toUpperCase();
        if (normalizedMode != null && !List.of("RAZORPAY", "ADMIN_MANUAL").contains(normalizedMode)) {
            throw new BadRequestException("Invalid payment mode");
        }
        String normalizedSearch = search == null || search.isBlank() ? null : search.trim();
        LocalDateTime from = fromDate == null ? null : fromDate.atStartOfDay();
        LocalDateTime toExclusive = toDate == null ? null : toDate.plusDays(1).atStartOfDay();
        return reads.payments(academicYearId,null,null,from,toExclusive,paymentStatus==null?null:paymentStatus.name(),normalizedMode,normalizedSearch);
    }
    @GetMapping("/passes") public List<PassResponse> passes(@RequestParam(required=false) String search,@RequestParam(required=false) Long academicYearId, @RequestParam(required=false) String branch, @RequestParam(required=false) Integer studyYear) {
        return reads.passes(academicYearId,null,null,search,branch,studyYear);
    }
    @GetMapping("/passes/{id}") public PassResponse pass(@PathVariable Long id){return passService.getPassForAdmin(id);}
    @GetMapping("/passes/{id}/photo") public ResponseEntity<byte[]> passPhoto(@PathVariable Long id){return passService.passPhotoForAdmin(id);}
    @GetMapping("/passes/{id}/download") public ResponseEntity<byte[]> downloadPass(@PathVariable Long id){PassResponse pass=passService.getPassForAdmin(id);return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=bus-pass-"+pass.getRollNumber()+".pdf").body(passService.generatePdfForAdmin(id));}
    @GetMapping("/notifications") public List<NotificationResponse> notifications(){return notificationRepo.findAll().stream().map(NotificationResponse::fromNotification).toList();}
    @GetMapping("/profile") public Map<String,Object> profile(){Admin a=adminRepo.findById(getCurrentUser().getId()).orElseThrow(()->new ResourceNotFoundException("Admin not found"));Map<String,Object> r=new LinkedHashMap<>();r.put("adminId",a.getAdminId());r.put("name",a.getName());r.put("email",a.getEmail());r.put("phoneNumber",a.getPhoneNumber());r.put("status",a.getStatus());return r;}
    @GetMapping("/students/{id}/transport") public Map<String,Object> studentTransport(@PathVariable Long id){Map<String,Object> r=new LinkedHashMap<>();r.put("student",reads.profile(id));var yearHistory=studentHistoryService.history(id);r.put("history",yearHistory);r.put("assignments",yearHistory.stream().flatMap(y->y.getAllocations().stream()).toList());r.put("fees",yearHistory.stream().flatMap(y->y.getFees().stream()).toList());r.put("passes",yearHistory.stream().flatMap(y->y.getPasses().stream()).toList());r.put("transfers",yearHistory.stream().flatMap(y->y.getTransfers().stream()).toList());r.put("applications",yearHistory.stream().flatMap(y->y.getApplications().stream()).toList());r.put("payments",yearHistory.stream().flatMap(y->y.getPayments().stream()).toList());return r;}


    @PostMapping("/academic-years")
    public AcademicYear createAcademicYear(@Valid @RequestBody CreateAcademicYearRequest req) {
        return adminService.createAcademicYear(req);
    }

    @GetMapping("/academic-years")
    public List<AcademicYear> getAcademicYears() {
        return academicYearRepo.findAll();
    }

    @GetMapping("/audit-logs")
    public List<AuditLog> getAuditLogs() {
        return auditService.getLogsList();
    }

    @GetMapping("/reports/summary")
    public DashboardResponse getSummaryReport() {
        return adminService.getDashboard();
    }
    @GetMapping("/reports/students")
    public Object studentReport(@ModelAttribute TransportReportFilter filter, @RequestParam(defaultValue="true") boolean unpaged, Pageable pageable) {
        if (unpaged) return reportService.report(null,filter,Pageable.unpaged()).getContent();
        var size = Math.min(250, pageable.getPageSize());
        return reportService.report(null, filter, org.springframework.data.domain.PageRequest.of(pageable.getPageNumber(), size));
    }
    @GetMapping("/reports/students/export/{format}") public ResponseEntity<byte[]> exportStudentReport(@PathVariable String format,@ModelAttribute TransportReportFilter filter){return reportDownload(format,filter,null,"LBRCE College Transport Report");}
    private ResponseEntity<byte[]> reportDownload(String format,TransportReportFilter filter,Long busId,String title){boolean excel="excel".equalsIgnoreCase(format)||"xlsx".equalsIgnoreCase(format);boolean pdf="pdf".equalsIgnoreCase(format);if(!excel&&!pdf)throw new com.web.sms.exception.BadRequestException("Export format must be excel or pdf");byte[] body=excel?reportService.excel(busId,filter,title):reportService.pdf(busId,filter,title);String ext=excel?"xlsx":"pdf";MediaType type=excel?MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"):MediaType.APPLICATION_PDF;return ResponseEntity.ok().contentType(type).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=transport-report."+ext).body(body);}
    private EntityStatus parseEntityStatus(String s){try{return EntityStatus.valueOf(s.toUpperCase());}catch(Exception e){throw new com.web.sms.exception.BadRequestException("Invalid status");}}
}
