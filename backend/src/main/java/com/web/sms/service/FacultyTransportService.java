package com.web.sms.service;
import com.web.sms.entity.*;
import com.web.sms.repository.*;
import com.web.sms.dto.request.FacultyTransportRequest;
import com.web.sms.dto.response.BoardingPointResponse;
import com.web.sms.enums.*;
import com.web.sms.exception.*;
import com.web.sms.security.UserPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class FacultyTransportService {
 @org.springframework.beans.factory.annotation.Autowired private TransportReadService reads;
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
 public record Overview(List<FacultyTransport> records, Map<String,Object> options) {}

 public Overview overview(UserPrincipal actor, Long yearId) {
  AcademicYear selected = year(yearId);
  Set<Long> scope = readScope(actor, selected);
  return new Overview(list(selected, scope), options(selected, scope));
 }

 public Overview compactOverview(UserPrincipal actor, Long yearId) {
  List<AcademicYear> availableYears = years.findAll();
  AcademicYear selected = availableYears.stream()
    .filter(candidate -> yearId == null ? candidate.isActive() : candidate.getId().equals(yearId))
    .findFirst().orElseThrow(() -> yearId == null
            ? new BadRequestException("No active academic year")
            : new ResourceNotFoundException("Academic year not found"));
  Set<Long> scope = readScope(actor, selected);
  List<Map<String,Object>> visibleBuses = scope == null ? reads.busChoices() : busCapacityOptions(selected, scope);
  return new Overview(list(selected, scope), Map.of("academicYearId", selected.getId(),
          "editable", selected.isActive(), "years", availableYears, "buses", visibleBuses));
 }

 public List<BoardingPointResponse> boardingPoints(UserPrincipal actor, Long yearId, Long busId) {
  AcademicYear selected = year(yearId);
  Set<Long> scope = readScope(actor, selected);
  if (scope != null && !scope.contains(busId)) {
   throw new ForbiddenException("Boarding points are restricted to your assigned buses");
  }
  return reads.boardingPoints(busId, false);
 }

 private Set<Long> readScope(UserPrincipal actor, AcademicYear selected) {
  return actor.getRole() == Role.ADMIN ? null : reads.facultyBusScope(actor.getId(), selected.getId(), selected.isActive());
 }

 public Map<String,Object> options(UserPrincipal actor,Long yearId){
  AcademicYear selected = year(yearId);
  return options(selected, readScope(actor, selected));
 }

 private Map<String,Object> options(AcademicYear y, Set<Long> ids) {
  return Map.of("academicYearId",y.getId(),"editable",y.isActive(),"years",years.findAll(),
   "buses",busCapacityOptions(y, ids),
   "points",reads.boardingPointsForBuses(ids));
 }

 private List<Map<String,Object>> busCapacityOptions(AcademicYear year, Set<Long> ids) {
  if (ids != null && ids.isEmpty()) return List.of();
  return reads.buses(year.getId(),false,null).stream().filter(bus -> ids == null || ids.contains(bus.getId()))
    .<Map<String,Object>>map(bus -> Map.of("id", bus.getId(), "busNumber", bus.getBusNumber(),
        "students", bus.getStudentCount(), "faculty", bus.getFacultyCount(),
        "capacity", bus.getTotalSeats() == null ? 0 : bus.getTotalSeats())).toList();
 }
 public List<FacultyTransport> list(UserPrincipal actor,Long yearId){
  AcademicYear selected=year(yearId);
  return list(selected, readScope(actor, selected));
 }

 private List<FacultyTransport> list(AcademicYear selected, Set<Long> scope) {
  if (scope == null) return faculty.findByAcademicYearIdOrderByNameAsc(selected.getId());
  if (scope.isEmpty()) return List.of();
  return faculty.findByAcademicYearIdAndBusIdInOrderByNameAsc(selected.getId(), scope);
 }
 @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED) public FacultyTransport save(UserPrincipal actor,Long id,Long yearId,FacultyTransportRequest req){
  AcademicYear y = years.lockActiveYear().orElseThrow(() -> new BadRequestException("No active academic year"));
  if (yearId != null && !yearId.equals(y.getId())) {
   throw new BadRequestException("Historical faculty records are read-only; register a new allocation for the active year");
  }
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
