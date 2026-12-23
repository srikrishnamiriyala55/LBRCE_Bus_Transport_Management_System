package com.web.sms.service;

import com.web.sms.dto.request.BusApplicationRequest;
import com.web.sms.dto.request.UpdateApplicationRequest;
import com.web.sms.dto.response.ApplicationResponse;
import com.web.sms.entity.*;
import com.web.sms.enums.ApplicationStatus;
import com.web.sms.enums.EntityStatus;
import com.web.sms.exception.BadRequestException;
import com.web.sms.exception.ResourceNotFoundException;
import com.web.sms.repository.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class ApplicationService {
    @org.springframework.beans.factory.annotation.Autowired
    private com.web.sms.service.BusCapacityService capacity;
    @org.springframework.beans.factory.annotation.Autowired
    private FeeService feeService;


    private final BusApplicationRepository appRepo;
    private final StudentRepository studentRepo;
    private final BusRepository busRepo;
    private final BoardingPointsRepository boardingPointRepo;
    private final AcademicYearRepository academicYearRepo;
    private final TransportAllocationRepository allocationRepo;
    private final FeeRepository feeRepo;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final StudentAcademicDetailsRepository academicDetailsRepo;

    public ApplicationService(BusApplicationRepository appRepo,
                              StudentRepository studentRepo,
                              BusRepository busRepo,
                              BoardingPointsRepository boardingPointRepo,
                              AcademicYearRepository academicYearRepo,
                              TransportAllocationRepository allocationRepo,
                              FeeRepository feeRepo,
                              NotificationService notificationService, AuditService auditService,
                              StudentAcademicDetailsRepository academicDetailsRepo) {
        this.appRepo = appRepo;
        this.studentRepo = studentRepo;
        this.busRepo = busRepo;
        this.boardingPointRepo = boardingPointRepo;
        this.academicYearRepo = academicYearRepo;
        this.allocationRepo = allocationRepo;
        this.feeRepo = feeRepo;
        this.notificationService = notificationService;
        this.auditService = auditService;
        this.academicDetailsRepo = academicDetailsRepo;
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApplicationResponse submitApplication(Long studentId, BusApplicationRequest req) {
        AcademicYear year = lockActiveAcademicYear();
        if (req.getAcademicYearId() != null && !req.getAcademicYearId().equals(year.getId())) {
            throw new BadRequestException("The academic year changed. Refresh the application form and try again");
        }
        Student student = studentRepo.findByIdForUpdate(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));

        if (!"ACTIVE".equalsIgnoreCase(student.getStatus())) {
            throw new BadRequestException("Only active students can apply for transportation");
        }

        if (student.getPhotoData() == null || student.getPhotoData().length == 0) {
            throw new BadRequestException("A student photo must be recorded by the transport office before applying");
        }

        if (academicDetailsRepo.findByStudentIdAndAcademicYearId(studentId, year.getId()).isEmpty()) {
            throw new BadRequestException("Your academic details are not registered for " + year.getYearName() + ". Contact the transport office before applying.");
        }

        if (allocationRepo.findByStudentIdAndAcademicYearIdAndStatus(studentId, year.getId(), EntityStatus.ACTIVE).isPresent()) {
            throw new BadRequestException("A bus is already allocated to you. Use the transfer workflow to request a different bus");
        }

        Bus bus = busRepo.findById(req.getBusId())
                .orElseThrow(() -> new ResourceNotFoundException("Selected bus not found"));

        if (bus.getStatus() != EntityStatus.ACTIVE || bus.getIncharge() == null ||
                !"ACTIVE".equalsIgnoreCase(bus.getIncharge().getStatus())) {
            throw new BadRequestException("The selected bus is not currently accepting applications");
        }

        BoardingPoints boardingPoint = boardingPointRepo.findById(req.getBoardingPointId())
                .orElseThrow(() -> new ResourceNotFoundException("Boarding point not found"));

        if (!boardingPoint.getBus().getId().equals(bus.getId())) {
            throw new BadRequestException("The selected boarding point does not belong to the selected bus");
        }
        if (boardingPoint.getStatus() != EntityStatus.ACTIVE) {
            throw new BadRequestException("The selected boarding point is inactive");
        }

        List<BusApplication> activeApps = appRepo.findByStudentIdAndAcademicYearIdAndStatusIn(
                studentId, year.getId(), List.of(ApplicationStatus.PENDING, ApplicationStatus.UNDER_REVIEW)
        );
        if (!activeApps.isEmpty()) {
            throw new BadRequestException("You already have a pending application for this academic year");
        }

        BusApplication app = new BusApplication();
        app.setStudent(student);
        app.setBus(bus);
        app.setBoardingPoint(boardingPoint);
        app.setAcademicYear(year);
        app.setStatus(ApplicationStatus.PENDING);
        captureApplicationSnapshot(app);
        app.setAppliedAt(LocalDateTime.now());
        app.setCreatedAt(LocalDateTime.now());

        BusApplication saved = appRepo.save(app);

        notificationService.createNotification(
                student.getRollNumber(),
                "Application Submitted",
                "Your bus application for " + bus.getBusNumber() + " at " + boardingPoint.getStationName() + " has been submitted.",
                "APPLICATION"
        );
        if (bus.getIncharge() != null) notificationService.createNotification(bus.getIncharge().getTeacherId(), "New Bus Application", "New student application received for your bus.", "APPLICATION");

        return ApplicationResponse.fromApplication(saved);
    }

    /* private void storeStudentPhoto(Student student, MultipartFile photo) {
        if (photo == null || photo.isEmpty()) {
            throw new BadRequestException("A recent student photo is required");
        }
        if (photo.getSize() > 2L * 1024 * 1024) {
            throw new BadRequestException("Student photo must not exceed 2 MB");
        }
        byte[] bytes;
        try {
            bytes = photo.getBytes();
        } catch (IOException exception) {
            throw new BadRequestException("Unable to read the uploaded student photo");
        }
        boolean jpeg = bytes.length >= 3 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8 && (bytes[2] & 0xff) == 0xff;
        boolean png = bytes.length >= 8 && (bytes[0] & 0xff) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4e && bytes[3] == 0x47;
        if (!jpeg && !png) {
            throw new BadRequestException("Student photo must be a valid JPEG or PNG image");
        }
        student.setPhotoData(bytes);
        student.setPhotoContentType(jpeg ? MediaType.IMAGE_JPEG_VALUE : MediaType.IMAGE_PNG_VALUE);
        studentRepo.save(student);
    }

    private void updateStudentDetails(Student student, BusApplicationRequest req) {
        if ((req.getSemester() + 1) / 2 != req.getYear()) {
            throw new BadRequestException("Semester must correspond to the selected study year");
        }
        if ("MBA".equalsIgnoreCase(req.getBranch()) && req.getYear() > 2) {
            throw new BadRequestException("MBA is a two-year programme; select year 1 or 2");
        }
        String email = req.getEmail().trim().toLowerCase();
        if (studentRepo.existsByEmailAndIdNot(email, student.getId())) {
            throw new BadRequestException("Another student account already uses this email address");
        }
        student.setName(req.getName().trim());
        student.setEmail(email);
        student.setPhoneNumber(req.getPhoneNumber().trim());
        student.setDob(req.getDob());
        student.setGender(req.getGender());
        student.setAddress(req.getAddress().trim());
        student.setBranch(req.getBranch().trim().toUpperCase());
        student.setYear(req.getYear());
        student.setSemester(req.getSemester());
        student.setBloodGroup(req.getBloodGroup());
        student.setParentName(req.getParentName().trim());
        student.setParentPhoneNumber(req.getParentPhoneNumber().trim());
    } */

    public Page<ApplicationResponse> getStudentApplications(Long studentId, Pageable pageable) {
        return appRepo.findByStudentId(studentId, pageable)
                .map(ApplicationResponse::fromApplication);
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApplicationResponse updateApplication(Long applicationId,UpdateApplicationRequest req,String actor){
        AcademicYear year = lockActiveAcademicYear();
        BusApplication app=appRepo.findByIdForUpdate(applicationId).orElseThrow(()->new ResourceNotFoundException("Application not found"));
        requireActiveAcademicYear(app, year);
        if(app.getStatus()!=ApplicationStatus.PENDING&&app.getStatus()!=ApplicationStatus.UNDER_REVIEW)throw new BadRequestException("Only pending applications can be edited");
        Bus bus=busRepo.findById(req.getBusId()).orElseThrow(()->new ResourceNotFoundException("Selected bus not found"));
        BoardingPoints point=boardingPointRepo.findById(req.getBoardingPointId()).orElseThrow(()->new ResourceNotFoundException("Boarding point not found"));
        if(bus.getStatus()!=EntityStatus.ACTIVE||bus.getIncharge()==null||!"ACTIVE".equalsIgnoreCase(bus.getIncharge().getStatus()))throw new BadRequestException("The selected bus is not accepting applications");
        if(!point.getBus().getId().equals(bus.getId())||point.getStatus()!=EntityStatus.ACTIVE)throw new BadRequestException("Select an active boarding point belonging to the selected bus");
        String old=app.getBus().getBusNumber()+" / "+app.getBoardingPoint().getStationName();
        app.setBus(bus);app.setBoardingPoint(point);app.setRemarks(req.getRemarks()==null?null:req.getRemarks().trim());captureApplicationSnapshot(app);
        BusApplication saved=appRepo.save(app);auditService.log(actor,"ADMIN","APPLICATION_UPDATED","BUS_APPLICATION",String.valueOf(applicationId),old,bus.getBusNumber()+" / "+point.getStationName(),null);return ApplicationResponse.fromApplication(saved);
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void deleteApplication(Long applicationId,String actor){
        AcademicYear year = lockActiveAcademicYear();
        BusApplication app=appRepo.findByIdForUpdate(applicationId).orElseThrow(()->new ResourceNotFoundException("Application not found"));
        requireActiveAcademicYear(app, year);
        if(app.getStatus()==ApplicationStatus.APPROVED||allocationRepo.existsByApplicationId(applicationId))throw new BadRequestException("Approved or allocated applications cannot be deleted");
        ApplicationStatus previous=app.getStatus();app.setStatus(ApplicationStatus.CANCELLED);app.setReviewedAt(LocalDateTime.now());app.setReviewedBy(actor);app.setRemarks("Cancelled by administrator; record retained for audit");appRepo.save(app);auditService.log(actor,"ADMIN","APPLICATION_CANCELLED","BUS_APPLICATION",String.valueOf(applicationId),previous.name(),"CANCELLED","Historical record retained");
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApplicationResponse approveApplication(Long applicationId, String reviewerId) {
        return approveApplication(applicationId, reviewerId, null);
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApplicationResponse approveApplication(Long applicationId, String reviewerId, Long authorizedBusId) {
        AcademicYear year = lockActiveAcademicYear();
        Long studentId = appRepo.findStudentId(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found"));
        Student student = studentRepo.findByIdForUpdate(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found"));
        if (!"ACTIVE".equalsIgnoreCase(student.getStatus())) {
            throw new BadRequestException("Student must have an active account before allocation");
        }
        BusApplication app = appRepo.findByIdForUpdate(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found"));
        if (authorizedBusId != null && !app.getBus().getId().equals(authorizedBusId)) {
            throw new com.web.sms.exception.ForbiddenException("This application does not belong to your assigned bus");
        }
        requireActiveAcademicYear(app, year);

        if (app.getStatus() == ApplicationStatus.APPROVED) {
            return ApplicationResponse.fromApplication(app);
        }
        if (app.getStatus() != ApplicationStatus.PENDING && app.getStatus() != ApplicationStatus.UNDER_REVIEW) {
            throw new BadRequestException("Only pending applications can be approved");
        }

        Bus bus = busRepo.findByIdForUpdate(app.getBus().getId()).orElseThrow(() -> new ResourceNotFoundException("Bus not found"));
        if (authorizedBusId != null && (bus.getIncharge() == null || !reviewerId.equalsIgnoreCase(bus.getIncharge().getTeacherId()))) {
            throw new com.web.sms.exception.ForbiddenException("The bus is no longer assigned to this in-charge");
        }
        java.util.Optional<TransportAllocation> existingAllocation = allocationRepo.findActiveForUpdate(
                app.getStudent().getId(), app.getAcademicYear().getId());
        if (existingAllocation.isPresent()) {
            TransportAllocation existing = existingAllocation.get();
            if (!existing.getBus().getId().equals(bus.getId()) ||
                    !existing.getBoardingPoint().getId().equals(app.getBoardingPoint().getId())) {
                throw new BadRequestException("Student already has an active allocation for a different bus or boarding point; use the transfer workflow");
            }
            app.setStatus(ApplicationStatus.APPROVED);
            app.setReviewedAt(LocalDateTime.now());
            app.setReviewedBy(reviewerId);
            existing.setApplication(app);
            allocationRepo.save(existing);
            BusApplication reconciled = appRepo.save(app);
            notificationService.createNotification(app.getStudent().getRollNumber(), "Application Approved",
                    "Your existing " + bus.getBusNumber() + " transportation assignment has been verified and approved.", "APPLICATION");
            auditService.log(reviewerId,"INCHARGE","APPLICATION_APPROVED","BUS_APPLICATION",String.valueOf(app.getId()),"PENDING","APPROVED",null);
            return ApplicationResponse.fromApplication(reconciled);
        }

        long occupied = capacity.occupied(bus.getId(), app.getAcademicYear().getId());
        int seatLimit = bus.getTotalSeats() != null ? bus.getTotalSeats() : 0;
        if (bus.getStatus() != EntityStatus.ACTIVE || bus.getIncharge() == null ||
                !"ACTIVE".equalsIgnoreCase(bus.getIncharge().getStatus()) ||
                app.getBoardingPoint().getStatus() != EntityStatus.ACTIVE) {
            throw new BadRequestException("The selected bus or boarding point is no longer active");
        }
        if (occupied >= seatLimit) {
            throw new BadRequestException("Bus " + bus.getBusNumber() + " has no available seats");
        }
        app.setStatus(ApplicationStatus.APPROVED);
        app.setReviewedAt(LocalDateTime.now());
        app.setReviewedBy(reviewerId);
        BusApplication updatedApp = appRepo.save(app);

        TransportAllocation allocation = new TransportAllocation();
        allocation.setStudent(app.getStudent());
        allocation.setBus(app.getBus());
        allocation.setBoardingPoint(app.getBoardingPoint());
        allocation.setAcademicYear(app.getAcademicYear());
        allocation.setApplication(updatedApp);
        allocation.setStatus(EntityStatus.ACTIVE);
        allocation.setAllocatedAt(LocalDateTime.now());
        allocation.setCreatedAt(LocalDateTime.now());
        captureHistoricalSnapshot(allocation, app);
        TransportAllocation savedAllocation = allocationRepo.save(allocation);

        long occupiedSeats = capacity.occupied(bus.getId(), app.getAcademicYear().getId());
        bus.setAvailableSeats(Math.max(0, (bus.getTotalSeats() != null ? bus.getTotalSeats() : 0) - (int) occupiedSeats));
        busRepo.save(bus);

        Fee fee = feeRepo.findYearFeeForUpdate(studentId, year.getId()).orElseGet(Fee::new);
        if (fee.getId() != null) feeService.requireNoOpenOnlinePayment(fee.getId());
        fee.setStudent(student);
        fee.setAcademicYear(year);
        fee.setAllocation(savedAllocation);
        Long tariff = app.getBoardingPoint().getFeeAmount();
        if (tariff == null || tariff <= 0) throw new BadRequestException("The boarding point needs a valid fee before allocation");
        fee.setTotalAmount(tariff);
        long paid = fee.getPaidAmount() == null ? 0 : fee.getPaidAmount();
        fee.setPaidAmount(paid);
        fee.setStatus(paid >= tariff ? "PAID" : paid > 0 ? "PARTIALLY_PAID" : "PENDING");
        feeService.checkAndGeneratePass(fee);
        feeRepo.save(fee);

        notificationService.createNotification(
                app.getStudent().getRollNumber(),
                "Application Approved",
                "Your bus transportation application for " + bus.getBusNumber() + " has been APPROVED. Transportation fee has been generated.",
                "APPLICATION"
        );
        auditService.log(reviewerId,"INCHARGE","APPLICATION_APPROVED","BUS_APPLICATION",String.valueOf(app.getId()),"PENDING","APPROVED",null);

        return ApplicationResponse.fromApplication(updatedApp);
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public ApplicationResponse rejectApplication(Long applicationId, String remarks, String confirmation, String reviewerId, Long authorizedBusId) {
        AcademicYear year = lockActiveAcademicYear();
        BusApplication app = appRepo.findByIdForUpdate(applicationId)
                .orElseThrow(() -> new ResourceNotFoundException("Application not found"));
        if (authorizedBusId != null && !app.getBus().getId().equals(authorizedBusId)) {
            throw new com.web.sms.exception.ForbiddenException("This application does not belong to your assigned bus");
        }
        requireActiveAcademicYear(app, year);
        String snapshotRollNumber = app.getRollNumberSnapshot();
        String displayedRollNumber = snapshotRollNumber == null || snapshotRollNumber.isBlank()
                ? app.getStudent().getRollNumber() : snapshotRollNumber.trim();
        StudentActionConfirmation.require(confirmation, "Reject", displayedRollNumber);

        if (app.getStatus() != ApplicationStatus.PENDING && app.getStatus() != ApplicationStatus.UNDER_REVIEW) {
            throw new BadRequestException("Only pending applications can be rejected");
        }

        ApplicationStatus previous = app.getStatus();
        app.setStatus(ApplicationStatus.REJECTED);
        app.setRemarks(remarks);
        app.setReviewedAt(LocalDateTime.now());
        app.setReviewedBy(reviewerId);
        BusApplication updatedApp = appRepo.save(app);

        notificationService.createNotification(
                app.getStudent().getRollNumber(),
                "Application Rejected",
                "Your bus application for " + app.getBus().getBusNumber() + " was rejected. Reason: " + remarks,
                "APPLICATION"
        );
        auditService.log(reviewerId, authorizedBusId == null ? "ADMIN" : "INCHARGE", "APPLICATION_REJECTED",
                "BUS_APPLICATION", String.valueOf(app.getId()), previous.name(), "REJECTED", null);

        return ApplicationResponse.fromApplication(updatedApp);
    }

    public Page<ApplicationResponse> getApplicationsByBus(Long busId, ApplicationStatus status, Pageable pageable) {
        return getApplicationsByBus(busId, status, null, pageable);
    }

    public Page<ApplicationResponse> getApplicationsByBus(Long busId, ApplicationStatus status, Long academicYearId, Pageable pageable) {
        return appRepo.searchForIncharge(busId,academicYearId,status,pageable).map(ApplicationResponse::fromApplication);
    }

    private AcademicYear lockActiveAcademicYear() {
        return academicYearRepo.lockActiveYear()
                .orElseThrow(() -> new BadRequestException("No active academic year is configured"));
    }

    private void requireActiveAcademicYear(BusApplication application, AcademicYear active) {
        if (application.getAcademicYear() == null || !active.getId().equals(application.getAcademicYear().getId())) {
            throw new BadRequestException("Historical applications are read-only. Actions are allowed only for " + active.getYearName());
        }
    }

    private void captureHistoricalSnapshot(TransportAllocation allocation, BusApplication application) {
        Student student = application.getStudent();
        Bus bus = application.getBus();
        BoardingPoints point = application.getBoardingPoint();
        var academic = academicDetailsRepo.findByStudentIdAndAcademicYearId(student.getId(), application.getAcademicYear().getId()).orElse(null);
        allocation.setStudentNameSnapshot(student.getName());
        allocation.setRollNumberSnapshot(student.getRollNumber());
        allocation.setPhoneNumberSnapshot(student.getPhoneNumber());
        allocation.setBranchSnapshot(academic != null ? academic.getBranch() : student.getBranch());
        allocation.setStudyYearSnapshot(academic != null ? academic.getYear() : student.getYear());
        allocation.setSemesterSnapshot(academic != null ? academic.getSemester() : student.getSemester());
        allocation.setBusNumberSnapshot(bus.getBusNumber());
        allocation.setStartingPointSnapshot(bus.getStartingPoint());
        allocation.setEndingPointSnapshot(bus.getEndingPoint());
        allocation.setBoardingPointSnapshot(point.getStationName());
        allocation.setAnnualFeeSnapshot(point.getFeeAmount());
        if (bus.getIncharge() != null) {
            allocation.setInchargeNameSnapshot(bus.getIncharge().getName());
            allocation.setInchargeTeacherIdSnapshot(bus.getIncharge().getTeacherId());
        }
    }

    private void captureApplicationSnapshot(BusApplication application){
        application.setStudentNameSnapshot(application.getStudent().getName());
        application.setRollNumberSnapshot(application.getStudent().getRollNumber());
        application.setBusNumberSnapshot(application.getBus().getBusNumber());
        application.setStartingPointSnapshot(application.getBus().getStartingPoint());
        application.setEndingPointSnapshot(application.getBus().getEndingPoint());
        application.setBoardingPointSnapshot(application.getBoardingPoint().getStationName());
        application.setAnnualFeeSnapshot(application.getBoardingPoint().getFeeAmount());
    }
}
