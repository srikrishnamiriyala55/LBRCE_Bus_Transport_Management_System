package com.web.sms.service;
import com.web.sms.repository.*;
import com.web.sms.enums.EntityStatus;
import org.springframework.stereotype.Service;
@Service
public class BusCapacityService {
 private final TransportAllocationRepository students;
 private final FacultyTransportRepository faculty;
 private final AcademicYearRepository years;
 public BusCapacityService(TransportAllocationRepository s,FacultyTransportRepository f,AcademicYearRepository y){students=s;faculty=f;years=y;}
 public Long activeYearId(){return years.findByActiveTrue().map(y->y.getId()).orElse(null);}
 public long students(Long bus,Long year){return year==null?0:students.countByBusIdAndAcademicYearIdAndStatus(bus,year,EntityStatus.ACTIVE);}
 public long faculty(Long bus,Long year){return year==null?0:faculty.countByBusIdAndAcademicYearIdAndStatus(bus,year,"ACTIVE");}
 public long facultyTotal(Long year){return year==null?0:faculty.countByAcademicYearIdAndStatus(year,"ACTIVE");}
 public long occupied(Long bus,Long year){return students(bus,year)+faculty(bus,year);}
 public long occupied(Long bus){return occupied(bus,activeYearId());}
 public com.web.sms.dto.response.BusResponse response(com.web.sms.entity.Bus bus){
  Long year=activeYearId();int s=(int)students(bus.getId(),year), f=(int)faculty(bus.getId(),year);
  var response=com.web.sms.dto.response.BusResponse.fromBus(bus,s+f);
  response.setStudentCount(s);response.setFacultyCount(f);
  response.setAvailableSeats(Math.max(0,(bus.getTotalSeats()==null?0:bus.getTotalSeats())-s-f));return response;
 }
}
