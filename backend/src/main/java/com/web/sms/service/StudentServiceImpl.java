package com.web.sms.service;

import com.web.sms.dto.response.DashboardResponse;
import com.web.sms.dto.response.StudentProfileResponse;
import com.web.sms.entity.AcademicYear;
import com.web.sms.entity.BusPass;
import com.web.sms.entity.Fee;
import com.web.sms.entity.Student;
import com.web.sms.entity.TransportAllocation;
import com.web.sms.entity.StudentAcademicDetails;
import com.web.sms.enums.EntityStatus;
import com.web.sms.enums.PassStatus;
import com.web.sms.exception.ResourceNotFoundException;
import com.web.sms.repository.AcademicYearRepository;
import com.web.sms.repository.BusPassRepository;
import com.web.sms.repository.FeeRepository;
import com.web.sms.repository.StudentRepository;
import com.web.sms.repository.TransportAllocationRepository;
import com.web.sms.repository.BusApplicationRepository;
import com.web.sms.repository.TransferRequestRepository;
import com.web.sms.repository.StudentAcademicDetailsRepository;
import com.web.sms.enums.ApplicationStatus;
import com.web.sms.enums.TransferStatus;
import java.util.List;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class StudentServiceImpl implements StudentService {
    @org.springframework.beans.factory.annotation.Autowired private StudentDashboardReadService dashboardReads;
    @org.springframework.beans.factory.annotation.Autowired private TransportReadService reads;

    private final StudentRepository studentRepository;
    private final TransportAllocationRepository transportAllocationRepository;
    private final FeeRepository feeRepository;
    private final BusPassRepository busPassRepository;
    private final AcademicYearRepository academicYearRepository;
    private final BusApplicationRepository applicationRepository;
    private final TransferRequestRepository transferRepository;
    private final StudentAcademicDetailsRepository academicDetailsRepository;

    public StudentServiceImpl(StudentRepository studentRepository,
                              TransportAllocationRepository transportAllocationRepository,
                              FeeRepository feeRepository,
                              BusPassRepository busPassRepository,
                              AcademicYearRepository academicYearRepository,
                              BusApplicationRepository applicationRepository,
                              TransferRequestRepository transferRepository, StudentAcademicDetailsRepository academicDetailsRepository) {
        this.studentRepository = studentRepository;
        this.transportAllocationRepository = transportAllocationRepository;
        this.feeRepository = feeRepository;
        this.busPassRepository = busPassRepository;
        this.academicYearRepository = academicYearRepository;
        this.applicationRepository = applicationRepository;
        this.transferRepository = transferRepository;
        this.academicDetailsRepository = academicDetailsRepository;
    }

    @Override
    public StudentProfileResponse getProfile(Long studentId) {
        return reads.profile(studentId);
    }

    @Override
    public DashboardResponse getDashboard(Long studentId) {
        return dashboardReads.dashboard(studentId);
    }

    @Override
    public StudentProfileResponse updateProfile(Long studentId, StudentProfileResponse dto) {
        Student student = studentRepository.findById(studentId)
                .orElseThrow(() -> new ResourceNotFoundException("Student not found with id: " + studentId));

        if (dto.getPhoneNumber() != null) student.setPhoneNumber(dto.getPhoneNumber());
        if (dto.getAddress() != null) student.setAddress(dto.getAddress());
        if (dto.getParentPhoneNumber() != null) student.setParentPhoneNumber(dto.getParentPhoneNumber());
        if (dto.getBloodGroup() != null) student.setBloodGroup(dto.getBloodGroup());

        Student updated = studentRepository.save(student);
        return StudentProfileResponse.fromStudent(updated);
    }
}
