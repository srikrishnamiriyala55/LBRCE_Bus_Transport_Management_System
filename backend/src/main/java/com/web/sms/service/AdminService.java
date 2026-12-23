package com.web.sms.service;

import com.web.sms.dto.request.CreateAcademicYearRequest;
import com.web.sms.dto.request.CreateStudentRequest;
import com.web.sms.dto.request.UpdateStudentRequest;
import com.web.sms.dto.request.StudentAcademicDetailsRequest;
import com.web.sms.dto.response.DashboardResponse;
import com.web.sms.dto.response.StudentProfileResponse;
import com.web.sms.entity.AcademicYear;
import com.web.sms.entity.Bus;
import com.web.sms.entity.Student;
import com.web.sms.entity.TransportAllocation;
import com.web.sms.enums.ApplicationStatus;
import com.web.sms.enums.EntityStatus;
import com.web.sms.enums.PassStatus;
import com.web.sms.enums.TransferStatus;
import com.web.sms.exception.BadRequestException;
import com.web.sms.repository.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.List;

@Service
public class AdminService {
    @org.springframework.beans.factory.annotation.Autowired
    private DashboardReadService dashboardReads;
    @org.springframework.beans.factory.annotation.Autowired
    private com.web.sms.service.BusCapacityService capacity;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;


    private final StudentRepository studentRepo;
    private final BusRepository busRepo;
    private final InchargeRepository inchargeRepo;
    private final BusApplicationRepository applicationRepo;
    private final BusPassRepository passRepo;
    private final FeeRepository feeRepo;
    private final TransportAllocationRepository allocationRepo;
    private final AcademicYearRepository academicYearRepo;
    private final PasswordEncoder passwordEncoder;
    private final TransferRequestRepository transferRepo;
    private final PaymentRepository paymentRepo;
    private final NotificationRepository notificationRepo;
    private final AuditService auditService;
    private final StudentAcademicDetailsRepository studentAcademicDetailsRepo;
    private final StudentAcademicDetailsService studentAcademicDetailsService;
    private final NotificationService notificationService;
    private final BusInchargeAssignmentRepository busInchargeAssignmentRepo;

    public AdminService(StudentRepository studentRepo,
                        BusRepository busRepo,
                        InchargeRepository inchargeRepo,
                        BusApplicationRepository applicationRepo,
                        BusPassRepository passRepo,
                        FeeRepository feeRepo,
                        TransportAllocationRepository allocationRepo,
                        AcademicYearRepository academicYearRepo,
                        PasswordEncoder passwordEncoder, TransferRequestRepository transferRepo,
                        PaymentRepository paymentRepo, NotificationRepository notificationRepo,
                        AuditService auditService, StudentAcademicDetailsRepository studentAcademicDetailsRepo,
                        StudentAcademicDetailsService studentAcademicDetailsService,
                        NotificationService notificationService,
                        BusInchargeAssignmentRepository busInchargeAssignmentRepo) {
        this.studentRepo = studentRepo;
        this.busRepo = busRepo;
        this.inchargeRepo = inchargeRepo;
        this.applicationRepo = applicationRepo;
        this.passRepo = passRepo;
        this.feeRepo = feeRepo;
        this.allocationRepo = allocationRepo;
        this.academicYearRepo = academicYearRepo;
        this.passwordEncoder = passwordEncoder;
        this.transferRepo = transferRepo;
        this.paymentRepo = paymentRepo;
        this.notificationRepo = notificationRepo;
        this.auditService = auditService;
        this.studentAcademicDetailsRepo = studentAcademicDetailsRepo;
        this.studentAcademicDetailsService = studentAcademicDetailsService;
        this.notificationService = notificationService;
        this.busInchargeAssignmentRepo = busInchargeAssignmentRepo;
    }


    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public com.web.sms.dto.response.BusResponse assignIncharge(Long busId,Long inchargeId,String actor){
        AcademicYear activeYear=academicYearRepo.lockActiveYear().orElseThrow(()->new BadRequestException("No active academic year is configured"));
        Bus bus=busRepo.findByIdForUpdate(busId).orElseThrow(()->new com.web.sms.exception.ResourceNotFoundException("Bus not found"));
        com.web.sms.entity.Incharge incharge=inchargeRepo.findByIdForUpdate(inchargeId).orElseThrow(()->new com.web.sms.exception.ResourceNotFoundException("In-Charge not found"));
        if(bus.getStatus()!=EntityStatus.ACTIVE)throw new BadRequestException("Only an active bus can receive an In-Charge");
        if(!"ACTIVE".equalsIgnoreCase(incharge.getStatus()))throw new BadRequestException("Only an active In-Charge can be assigned");
        java.util.List<Bus> existing=busRepo.findByInchargeId(inchargeId);
        if(!existing.isEmpty()&&!existing.get(0).getId().equals(busId))throw new BadRequestException("This In-Charge is already assigned to "+existing.get(0).getBusNumber());
        ensureNoPendingBusWorkflow(busId);
        String old=bus.getIncharge()==null?null:bus.getIncharge().getTeacherId();
        busInchargeAssignmentRepo.findByBusIdAndStatus(busId,"ACTIVE").forEach(assignment->{assignment.setStatus("ENDED");assignment.setEndedAt(LocalDateTime.now());busInchargeAssignmentRepo.save(assignment);});
        bus.setIncharge(incharge);bus.setUpdatedAt(LocalDateTime.now());busRepo.saveAndFlush(bus);
        var history=busInchargeAssignmentRepo.findByBusIdAndInchargeIdAndAcademicYearId(busId,inchargeId,activeYear.getId()).orElseGet(com.web.sms.entity.BusInchargeAssignment::new);
        history.setBus(bus);history.setIncharge(incharge);history.setAcademicYear(activeYear);history.setStatus("ACTIVE");history.setAssignedAt(LocalDateTime.now());history.setEndedAt(null);history.setAssignedBy(actor);busInchargeAssignmentRepo.save(history);
        auditService.log(actor,"ADMIN","BUS_INCHARGE_ASSIGNED","BUS",String.valueOf(busId),old,incharge.getTeacherId(),null);
        return capacity.response(bus);
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public com.web.sms.dto.response.BusResponse unassignIncharge(Long busId,String actor){
        academicYearRepo.lockActiveYear();
        Bus bus=busRepo.findByIdForUpdate(busId).orElseThrow(()->new com.web.sms.exception.ResourceNotFoundException("Bus not found"));
        if(bus.getIncharge()==null)return capacity.response(bus);
        ensureNoPendingBusWorkflow(busId);
        String old=bus.getIncharge().getTeacherId();busInchargeAssignmentRepo.findByBusIdAndStatus(busId,"ACTIVE").forEach(existing->{existing.setStatus("ENDED");existing.setEndedAt(LocalDateTime.now());busInchargeAssignmentRepo.save(existing);});bus.setIncharge(null);bus.setUpdatedAt(LocalDateTime.now());busRepo.save(bus);
        auditService.log(actor,"ADMIN","BUS_INCHARGE_UNASSIGNED","BUS",String.valueOf(busId),old,null,null);
        return capacity.response(bus);
    }

    private void ensureNoPendingBusWorkflow(Long busId){
        long applications=applicationRepo.countByBusIdAndStatusIn(busId,List.of(ApplicationStatus.PENDING,ApplicationStatus.UNDER_REVIEW));
        List<TransferStatus> active=List.of(TransferStatus.TRANSFER_REQUESTED,TransferStatus.OLD_INCHARGE_APPROVED,TransferStatus.NEW_INCHARGE_APPROVED);
        long transfers=transferRepo.countByCurrentBusIdAndStatusIn(busId,active)+transferRepo.countByRequestedBusIdAndStatusIn(busId,active);
        if(applications>0||transfers>0)throw new BadRequestException("Resolve "+applications+" pending application(s) and "+transfers+" active transfer workflow(s) before changing the bus In-Charge");
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void deactivateBus(Long busId,String actor){Bus b=busRepo.findByIdForUpdate(busId).orElseThrow(()->new com.web.sms.exception.ResourceNotFoundException("Bus not found"));long active=capacity.occupied(busId);if(active>0)throw new BadRequestException("Cannot deactivate a bus with "+active+" active student assignments");b.setStatus(EntityStatus.INACTIVE);b.setUpdatedAt(LocalDateTime.now());busRepo.save(b);auditService.log(actor,"ADMIN","BUS_DEACTIVATED","BUS",String.valueOf(busId),"ACTIVE","INACTIVE",null);}

    @Transactional(readOnly = true)
    public DashboardResponse getDashboard() {
        return dashboardReads.admin();
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public StudentProfileResponse createStudent(CreateStudentRequest req, MultipartFile photo) {
        String rollNumber=req.getRollNumber().trim().toUpperCase();
        String email=req.getEmail().trim().toLowerCase();
        if (studentRepo.existsByRollNumber(rollNumber)) {
            throw new BadRequestException("Student with roll number " + rollNumber + " already exists");
        }
        if (studentRepo.existsByEmail(email)) {
            throw new BadRequestException("Student with email " + email + " already exists");
        }
        validateAcademicProgress(req.getBranch(),req.getYear(),req.getSemester());

        Student s = new Student();
        s.setRollNumber(rollNumber);
        s.setName(req.getName().trim());
        s.setEmail(email);
        s.setPhoneNumber(req.getPhoneNumber().trim());
        s.setPassword(passwordEncoder.encode(req.getPassword()));
        s.setBranch(req.getBranch().trim().toUpperCase());
        s.setYear(req.getYear());
        s.setSemester(req.getSemester());
        s.setGender(req.getGender());
        s.setAddress(req.getAddress().trim());
        s.setDob(req.getDob());
        s.setBloodGroup(req.getBloodGroup());
        s.setParentName(req.getParentName().trim());
        s.setParentPhoneNumber(req.getParentPhoneNumber().trim());
        storePhoto(s,photo,true);
        s.setStatus("ACTIVE");
        LocalDateTime now=LocalDateTime.now();s.setCreatedAt(now);s.setUpdatedAt(now);

        Student saved = studentRepo.save(s);
        AcademicYear activeYear = academicYearRepo.findByActiveTrue().orElseThrow(() -> new BadRequestException("Create an active academic year before adding students"));
        return StudentProfileResponse.fromStudent(saved, studentAcademicDetailsService.upsert(saved, activeYear, req.getBranch(), req.getYear(), req.getSemester()));
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public StudentProfileResponse updateStudent(Long studentId, UpdateStudentRequest req, MultipartFile photo, String actor) {
        Student student=studentRepo.findByIdForUpdate(studentId).orElseThrow(()->new com.web.sms.exception.ResourceNotFoundException("Student not found"));
        validateAcademicProgress(req.getBranch(),req.getYear(),req.getSemester());
        String email=req.getEmail().trim().toLowerCase();
        String rollNumber=req.getRollNumber().trim().toUpperCase();
        if (!rollNumber.equals(student.getRollNumber()) && studentRepo.existsByRollNumber(rollNumber)) throw new BadRequestException("Student with roll number " + rollNumber + " already exists");
        if(studentRepo.existsByEmailAndIdNot(email,studentId))throw new BadRequestException("Another student account already uses this email address");
        student.setRollNumber(rollNumber);
        applyStudentDetails(student,req,email);
        storePhoto(student,photo,false);
        Student saved=studentRepo.save(student);
        academicYearRepo.findByActiveTrue().ifPresent(year -> studentAcademicDetailsService.upsert(saved, year, req.getBranch(), req.getYear(), req.getSemester()));
        auditService.log(actor,"ADMIN","STUDENT_UPDATED","STUDENT",String.valueOf(studentId),null,saved.getRollNumber(),null);
        return StudentProfileResponse.fromStudent(saved);
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public StudentProfileResponse updateStudentForIncharge(Long studentId, Long busId, UpdateStudentRequest req, MultipartFile photo, String actor) {
        TransportAllocation allocation=allocationRepo.findByStudentIdAndBusIdAndStatus(studentId,busId,EntityStatus.ACTIVE)
                .orElseThrow(()->new com.web.sms.exception.ForbiddenException("Student is not actively assigned to your bus"));
        Student student=studentRepo.findByIdForUpdate(allocation.getStudent().getId()).orElseThrow(()->new com.web.sms.exception.ResourceNotFoundException("Student not found"));
        validateAcademicProgress(req.getBranch(),req.getYear(),req.getSemester());
        String email=req.getEmail().trim().toLowerCase();
        if(studentRepo.existsByEmailAndIdNot(email,studentId))throw new BadRequestException("Another student account already uses this email address");
        applyStudentDetails(student,req,email);
        storePhoto(student,photo,false);
        Student saved=studentRepo.save(student);
        academicYearRepo.findByActiveTrue().ifPresent(year -> studentAcademicDetailsService.upsert(saved, year, req.getBranch(), req.getYear(), req.getSemester()));
        auditService.log(actor,"INCHARGE","STUDENT_UPDATED","STUDENT",String.valueOf(studentId),null,saved.getRollNumber(),"Assigned bus: "+allocation.getBus().getBusNumber());
        return StudentProfileResponse.fromStudent(saved);
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void archiveStudent(Long studentId, String confirmation, String actor) {
        var activeYear = academicYearRepo.lockActiveYear();
        // Production records are never physically deleted: applications,
        // allocations, fees, payments and passes are statutory/audit history.
        Student student=studentRepo.findByIdForUpdate(studentId).orElseThrow(()->new com.web.sms.exception.ResourceNotFoundException("Student not found"));
        StudentActionConfirmation.require(confirmation, "Archive", student.getRollNumber());
        String previous=student.getStatus();
        if ("ARCHIVED".equalsIgnoreCase(previous)) return;
        if (!"INACTIVE".equalsIgnoreCase(previous)) applyStudentStatus(student, "INACTIVE", actor, activeYear);
        student.setStatus("ARCHIVED");
        studentRepo.save(student);
        auditService.log(actor,"ADMIN","STUDENT_ARCHIVED","STUDENT",String.valueOf(studentId),previous,"ARCHIVED","Historical and financial records retained");
    }

    private void applyStudentDetails(Student s,UpdateStudentRequest req,String email){s.setName(req.getName().trim());s.setEmail(email);s.setPhoneNumber(req.getPhoneNumber().trim());s.setDob(req.getDob());s.setGender(req.getGender());s.setAddress(req.getAddress().trim());s.setBranch(req.getBranch().trim().toUpperCase());s.setYear(req.getYear());s.setSemester(req.getSemester());s.setBloodGroup(req.getBloodGroup());s.setParentName(req.getParentName().trim());s.setParentPhoneNumber(req.getParentPhoneNumber().trim());}
    private void validateAcademicProgress(String department,Integer year,Integer semester){if(year==null||semester==null||(semester+1)/2!=year)throw new BadRequestException("Semester must correspond to the selected study year");if("MBA".equalsIgnoreCase(department)&&year>2)throw new BadRequestException("MBA is a two-year programme; select year 1 or 2");}
    private void storePhoto(Student student, MultipartFile photo, boolean required) {
        if (!required && (photo == null || photo.isEmpty())) return;
        var image = UploadedImage.read(photo, "Student photo");
        student.setPhotoData(image.bytes());
        student.setPhotoContentType(image.contentType());
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public StudentProfileResponse updateStudentStatus(Long studentId, String requestedStatus, String confirmation, String actor) {
        var activeYear = academicYearRepo.lockActiveYear();
        Student student = studentRepo.findByIdForUpdate(studentId)
                .orElseThrow(() -> new com.web.sms.exception.ResourceNotFoundException("Student not found"));
        String next = requestedStatus == null ? "" : requestedStatus.trim().toUpperCase();
        if (!java.util.Set.of("ACTIVE", "INACTIVE").contains(next)) {
            throw new BadRequestException("Student status must be ACTIVE or INACTIVE");
        }
        if ("INACTIVE".equals(next)) StudentActionConfirmation.require(confirmation, "Deactivate", student.getRollNumber());
        return applyStudentStatus(student, next, actor, activeYear);
    }

    private StudentProfileResponse applyStudentStatus(Student student, String next, String actor,
            java.util.Optional<AcademicYear> activeYear) {
        Long studentId = student.getId();
        String previous = student.getStatus();
        if ("ARCHIVED".equalsIgnoreCase(previous)) throw new BadRequestException("Archived accounts require a new registration");
        if (next.equalsIgnoreCase(previous)) return StudentProfileResponse.fromStudent(student);

        if ("INACTIVE".equals(next) || "INACTIVE".equalsIgnoreCase(previous)) {
            activeYear.flatMap(year -> feeRepo.findYearFeeForUpdate(studentId, year.getId()))
                    .ifPresent(fee -> fee.setPassEligible(false));
            LocalDateTime now = LocalDateTime.now();
            List<Bus> affectedBuses = new java.util.ArrayList<>();
            List<com.web.sms.entity.TransportAllocation> allocations = allocationRepo.findByStudentId(studentId);
            allocations.stream().filter(a -> a.getStatus() == EntityStatus.ACTIVE).forEach(a -> {
                a.setStatus(EntityStatus.INACTIVE);
                a.setDeactivatedAt(now);
                if (affectedBuses.stream().noneMatch(bus -> bus.getId().equals(a.getBus().getId()))) affectedBuses.add(a.getBus());
            });
            allocationRepo.saveAll(allocations);

            List<com.web.sms.entity.BusPass> passes = passRepo.findByStudentId(studentId);
            passes.stream().filter(p -> p.getStatus() == PassStatus.ACTIVE).forEach(p -> {
                p.setStatus(PassStatus.REVOKED);
                p.setRevokedAt(now);
            });
            passRepo.saveAll(passes);

            List<com.web.sms.entity.BusApplication> applications = applicationRepo.findByStudentId(studentId);
            applications.stream().filter(a -> a.getStatus() == ApplicationStatus.PENDING || a.getStatus() == ApplicationStatus.UNDER_REVIEW)
                    .forEach(a -> { a.setStatus(ApplicationStatus.CANCELLED); a.setReviewedAt(now); a.setReviewedBy(actor); a.setRemarks("Student account deactivated"); });
            applicationRepo.saveAll(applications);

            List<com.web.sms.entity.TransferRequest> transfers = transferRepo.findByStudentId(studentId);
            transfers.stream().filter(t -> java.util.Set.of(TransferStatus.TRANSFER_REQUESTED,
                            TransferStatus.OLD_INCHARGE_APPROVED, TransferStatus.NEW_INCHARGE_APPROVED).contains(t.getStatus()))
                    .forEach(t -> { t.setStatus(TransferStatus.CANCELLED); t.setProcessedAt(now); t.setRemarks("Student account deactivated"); });
            transferRepo.saveAll(transfers);

            allocationRepo.flush();
            affectedBuses.forEach(bus -> {
                bus = busRepo.findByIdForUpdate(bus.getId()).orElseThrow();
                long occupied = capacity.occupied(bus.getId());
                bus.setAvailableSeats(Math.max(0, bus.getTotalSeats() - (int) occupied));
                busRepo.save(bus);
            });
        }

        student.revokeSessions();
        student.setStatus(next);
        Student saved = studentRepo.save(student);
        auditService.log(actor, "ADMIN", "STUDENT_STATUS_UPDATED", "STUDENT",
                String.valueOf(studentId), previous, next,
                "INACTIVE".equals(next) ? "Active allocations, passes, applications and transfers were safely closed" : null);
        return StudentProfileResponse.fromStudent(saved);
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public AcademicYear createAcademicYear(CreateAcademicYearRequest req) {
        String yearName = req.getYearName().trim();
        if (!yearName.matches("\\d{4}-\\d{2}")) {
            throw new BadRequestException("Academic year must use the format YYYY-YY, for example 2027-28");
        }
        List<AcademicYear> allYears = academicYearRepo.lockYearsForRollover();
        if (allYears.stream().anyMatch(year -> year.getYearName().equals(yearName))) {
            throw new BadRequestException("Academic year " + yearName + " already exists");
        }

        if(req.getStartDate()==null||req.getStartDate().isBlank()||req.getEndDate()==null||req.getEndDate().isBlank())throw new BadRequestException("Academic year start and end dates are required");
        LocalDate start=LocalDate.parse(req.getStartDate());
        LocalDate end=LocalDate.parse(req.getEndDate());
        if(start!=null&&end!=null&&!end.isAfter(start))throw new BadRequestException("Academic year end date must be after its start date");
        // A rollover closes operational access for the old year. Students keep
        // their accounts but must submit a new application in the new year.
        AcademicYear current = allYears.stream().filter(AcademicYear::isActive).findFirst().orElse(null);
        if (current != null && current.getStartDate() != null && !start.isAfter(current.getStartDate())) {
            throw new BadRequestException("The new academic year must start after the current academic year starts");
        }
        if (current != null) {
            long pending = applicationRepo.countByAcademicYearIdAndStatusIn(current.getId(),
                    List.of(ApplicationStatus.PENDING, ApplicationStatus.UNDER_REVIEW));
            if (pending > 0) throw new BadRequestException("Resolve " + pending + " pending application(s) before closing " + current.getYearName());
        }
        allYears.forEach(yearItem -> yearItem.setActive(false));
        AcademicYear next = new AcademicYear();
        next.setYearName(yearName);
        next.setStartDate(start);
        next.setEndDate(end);
        next.setActive(true);
        next.setCreatedAt(LocalDateTime.now());

        AcademicYear saved = academicYearRepo.saveAndFlush(next);
        LocalDateTime rolloverAt = LocalDateTime.now();
        busInchargeAssignmentRepo.closePastAssignments(saved.getId(), rolloverAt);
        busInchargeAssignmentRepo.copyCurrentBusAssignments(saved.getId(), rolloverAt);
        if (current != null) closeYear(current.getId(), saved, rolloverAt);

        return saved;
    }

    private void closeYear(Long oldYear, AcademicYear next, LocalDateTime now) {
        transferRepo.closePendingForYear(oldYear, now, List.of(TransferStatus.TRANSFER_REQUESTED,
                TransferStatus.OLD_INCHARGE_APPROVED, TransferStatus.NEW_INCHARGE_APPROVED));
        jdbc.update("""
                update student s join student_academic_details d on d.student_id=s.id
                set s.status='GRADUATED',s.updated_at=?,d.status='COMPLETED',d.updated_at=?
                where d.academic_year_id=? and s.status='ACTIVE'
                  and d.study_year >= case when upper(d.branch)='MBA' then 2 else 4 end
                """, now, now, oldYear);
        jdbc.update("""
                insert into student_academic_details
                    (student_id,academic_year_id,branch,study_year,semester,status,created_at,updated_at)
                select d.student_id,?,d.branch,d.study_year+1,d.study_year*2+1,'ACTIVE',?,?
                from student_academic_details d join student s on s.id=d.student_id
                where d.academic_year_id=? and s.status='ACTIVE'
                """, next.getId(), now, now, oldYear);
        jdbc.update("""
                update student s join student_academic_details d on d.student_id=s.id
                set s.branch=d.branch,s.year=d.study_year,s.semester=d.semester,s.updated_at=?
                where d.academic_year_id=?
                """, now, next.getId());
        jdbc.update("""
                insert into notification(recipient_roll_number,title,message,type,is_read,created_at)
                select distinct upper(s.student_id),?,?,'RENEWAL',false,?
                from transport_allocation a join student s on s.id=a.student_id
                where a.academic_year_id=? and a.status='ACTIVE' and s.status='ACTIVE'
                """, "Bus Renewal Required for " + next.getYearName(),
                "A new academic year has started. Your old pass has expired. Apply to renew your bus allocation.",
                now, oldYear);
        jdbc.update("""
                update bus_pass set status='EXPIRED',revoked_at=?,updated_at=?
                where academic_year_id=? and status='ACTIVE'
                """, now, now, oldYear);
        jdbc.update("""
                update transport_allocation set status='INACTIVE',deactivated_at=?,updated_at=?
                where academic_year_id=? and status='ACTIVE'
                """, now, now, oldYear);
        jdbc.update("update fee set pass_eligible=false where academic_year_id=? and pass_eligible=true",oldYear);
        jdbc.update("update bus set available_seats=total_seats where total_seats is not null");
    }


    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public StudentProfileResponse setStudentAcademicDetails(Long studentId, Long academicYearId, StudentAcademicDetailsRequest request, String actor) {
        Student student = studentRepo.findByIdForUpdate(studentId).orElseThrow(() -> new com.web.sms.exception.ResourceNotFoundException("Student not found"));
        AcademicYear year = academicYearRepo.findById(academicYearId).orElseThrow(() -> new com.web.sms.exception.ResourceNotFoundException("Academic year not found"));
        var details = studentAcademicDetailsService.upsert(student, year, request.getBranch(), request.getYear(), request.getSemester());
        // The legacy fields are retained temporarily for compatibility; only
        // update them when editing the currently active academic year.
        if (year.isActive()) { student.setBranch(details.getBranch()); student.setYear(details.getYear()); student.setSemester(details.getSemester()); studentRepo.save(student); }
        auditService.log(actor, "ADMIN", "STUDENT_ACADEMIC_DETAILS_SET", "STUDENT", String.valueOf(studentId), null,
                year.getYearName() + " / " + details.getBranch() + " / " + details.getYear() + " / " + details.getSemester(), null);
        return StudentProfileResponse.fromStudent(student, details);
    }
}
