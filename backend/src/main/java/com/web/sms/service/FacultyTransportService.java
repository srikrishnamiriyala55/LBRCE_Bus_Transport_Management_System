package com.web.sms.service;
import com.web.sms.entity.*;
import com.web.sms.repository.*;
import com.web.sms.dto.request.FacultyTransportRequest;
import com.web.sms.enums.*;
import com.web.sms.exception.*;
import com.web.sms.security.UserPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.*;

@Service
@Transactional(readOnly=true)
public class FacultyTransportService {
 private final FacultyTransportRepository faculty; private final BusRepository buses;
 private final BoardingPointsRepository points; private final AcademicYearRepository years;
 private final BusInchargeAssignmentRepository assignments; private final BusCapacityService capacity; private final AuditService audit;
 public FacultyTransportService(FacultyTransportRepository f,BusRepository b,BoardingPointsRepository p,AcademicYearRepository y,BusInchargeAssignmentRepository a,BusCapacityService c,AuditService log){faculty=f;buses=b;points=p;years=y;assignments=a;capacity=c;audit=log;}
 private AcademicYear year(Long id){return id==null?years.findByActiveTrue().orElseThrow(()->new BadRequestException("No active academic year")):years.findById(id).orElseThrow(()->new ResourceNotFoundException("Academic year not found"));}
 private Set<Long> visibleBusIds(UserPrincipal actor,AcademicYear selected){
  if(actor.getRole()==Role.ADMIN)return buses.findAll().stream().map(Bus::getId).collect(java.util.stream.Collectors.toSet());
  if(actor.getRole()!=Role.INCHARGE)return Set.of();
  if(selected.isActive())return buses.findByInchargeId(actor.getId()).stream().map(Bus::getId).collect(java.util.stream.Collectors.toSet());
  return assignments.findByInchargeId(actor.getId()).stream().filter(a->a.getAcademicYear().getId().equals(selected.getId())).map(a->a.getBus().getId()).collect(java.util.stream.Collectors.toSet());
 }
 private boolean allowed(UserPrincipal actor,Long bus,Long year){return visibleBusIds(actor,year(year)).contains(bus);}
 private void authorize(UserPrincipal actor,Long bus,Long year){if(!allowed(actor,bus,year))throw new ForbiddenException("Faculty records are restricted to your assigned bus and academic year");}
 public Map<String,Object> options(UserPrincipal actor,Long yearId){AcademicYear y=year(yearId);Set<Long> ids=visibleBusIds(actor,y);List<Bus> visible=buses.findAll().stream().filter(b->ids.contains(b.getId())).toList();
  return Map.of("academicYearId",y.getId(),"editable",y.isActive(),"years",years.findAll(),"buses",visible.stream().map(b->Map.of("id",b.getId(),"busNumber",b.getBusNumber(),"students",capacity.students(b.getId(),y.getId()),"faculty",capacity.faculty(b.getId(),y.getId()),"capacity",b.getTotalSeats()==null?0:b.getTotalSeats())).toList(),"points",points.findAll().stream().filter(p->visible.stream().anyMatch(b->b.getId().equals(p.getBus().getId()))).map(com.web.sms.dto.response.BoardingPointResponse::fromBoardingPoint).toList());
 }
 public List<FacultyTransport> list(UserPrincipal actor,Long yearId){AcademicYear y=year(yearId);Set<Long> ids=visibleBusIds(actor,y);return faculty.findByAcademicYearIdOrderByNameAsc(y.getId()).stream().filter(f->ids.contains(f.getBusId())).toList();}
 @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED) public FacultyTransport save(UserPrincipal actor,Long id,Long yearId,FacultyTransportRequest req){
  AcademicYear y=year(yearId);if(!y.isActive())throw new BadRequestException("Historical faculty records are read-only; register a new allocation for the active year");
  FacultyTransport f=id==null?new FacultyTransport():faculty.findByIdForUpdate(id).orElseThrow(()->new ResourceNotFoundException("Faculty allocation not found"));
  if(id!=null){authorize(actor,f.getBusId(),f.getAcademicYearId());if(!y.getId().equals(f.getAcademicYearId())||!req.busId().equals(f.getBusId()))throw new BadRequestException("Edit within the allocated bus and academic year");}
  authorize(actor,req.busId(),y.getId());
  Bus bus=buses.findByIdForUpdate(req.busId()).orElseThrow(()->new ResourceNotFoundException("Bus not found"));
  BoardingPoints point=points.findById(req.boardingPointId()).orElseThrow(()->new ResourceNotFoundException("Boarding point not found"));
  if(!point.getBus().getId().equals(bus.getId()))throw new BadRequestException("Boarding point must belong to the selected bus");
  boolean wasActive=id!=null&&"ACTIVE".equals(f.getStatus());boolean activate="ACTIVE".equals(req.status());
  if(activate&&(bus.getStatus()!=EntityStatus.ACTIVE||point.getStatus()!=EntityStatus.ACTIVE))throw new BadRequestException("Select an active bus and boarding point");
  if(activate&&!wasActive&&capacity.occupied(bus.getId(),y.getId())>=(bus.getTotalSeats()==null?0:bus.getTotalSeats()))throw new BadRequestException("Bus capacity is full, including students and faculty");
  String employee=req.employeeId().trim().toUpperCase(Locale.ROOT);
  if((id==null||!employee.equals(f.getEmployeeId()))&&faculty.existsByEmployeeIdAndAcademicYearId(employee,y.getId()))throw new BadRequestException("Faculty employee ID already has a transport record for this academic year");
  f.setEmployeeId(employee);f.setName(req.name().trim());f.setDepartment(req.department());f.setDesignation(req.designation().trim());f.setEmail(req.email().trim().toLowerCase(Locale.ROOT));f.setPhoneNumber(req.phoneNumber());f.setAddress(req.address().trim());f.setEmergencyContact(req.emergencyContact());f.setGender(req.gender());f.setDateOfBirth(req.dateOfBirth());f.setBusId(bus.getId());f.setBoardingPointId(point.getId());f.setAcademicYearId(y.getId());f.setBusNumber(bus.getBusNumber());f.setBoardingPoint(point.getStationName());f.setStatus(req.status());f.setUpdatedAt(LocalDateTime.now());
  if(id==null){f.setCreatedAt(LocalDateTime.now());f.setCreatedBy(actor.getLoginId());}
  faculty.saveAndFlush(f);bus.setAvailableSeats(Math.max(0,bus.getTotalSeats()-(int)capacity.occupied(bus.getId(),y.getId())));buses.save(bus);
  audit.log(actor.getLoginId(),actor.getRole().name(),id==null?"FACULTY_ALLOCATED":"FACULTY_UPDATED","FACULTY_TRANSPORT",String.valueOf(f.getId()),null,f.getStatus(),null);return f;
 }
}
