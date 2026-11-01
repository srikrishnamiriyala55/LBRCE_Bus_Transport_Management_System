package com.web.sms.service;

import com.web.sms.dto.request.FacultyTransportRequest;
import com.web.sms.entity.*;
import com.web.sms.enums.*;
import com.web.sms.exception.BadRequestException;
import com.web.sms.repository.*;
import com.web.sms.security.UserPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional(isolation=Isolation.READ_COMMITTED)
class FacultyCapacityIntegrationTest {
 @Autowired FacultyTransportService service;
 @Autowired FacultyTransportRepository faculty;
 @Autowired BusRepository buses;
 @Autowired BoardingPointsRepository points;
 @Autowired AcademicYearRepository years;
 @Autowired BusCapacityService capacity;

 @Test void persistedFacultyConsumesSeatAndReleaseRestoresIt(){
  var year=years.findByActiveTrue().orElseThrow();
  Bus bus=new Bus();bus.setBusNumber("TEST-"+UUID.randomUUID());bus.setStartingPoint("Test Origin");bus.setEndingPoint("Test Campus");bus.setStatus(EntityStatus.ACTIVE);bus.setTotalSeats(1);bus.setAvailableSeats(1);bus=buses.saveAndFlush(bus);
  BoardingPoints point=new BoardingPoints();point.setBus(bus);point.setStationName("Test Stop");point.setFeeAmount(100L);point.setStatus(EntityStatus.ACTIVE);point=points.saveAndFlush(point);
  UserPrincipal admin=new UserPrincipal(1L,"TEST_ADMIN",null,Role.ADMIN,"Test Admin","ACTIVE");
  var req=new FacultyTransportRequest("TEST_"+UUID.randomUUID().toString().replace("-",""),"Test Faculty","CSE","Professor","faculty@example.com","9876543210","Test Campus","","",null,bus.getId(),point.getId(),"ACTIVE");
  FacultyTransport saved=service.save(admin,null,year.getId(),req);
  assertEquals(1,capacity.occupied(bus.getId(),year.getId()));
  assertEquals(0,buses.findById(bus.getId()).orElseThrow().getAvailableSeats());
  var released=new FacultyTransportRequest(req.employeeId(),req.name(),req.department(),req.designation(),req.email(),req.phoneNumber(),req.address(),"","",null,bus.getId(),point.getId(),"INACTIVE");
  service.save(admin,saved.getId(),year.getId(),released);
  assertEquals(0,capacity.occupied(bus.getId(),year.getId()));
  assertEquals(1,buses.findById(bus.getId()).orElseThrow().getAvailableSeats());
  assertTrue(faculty.findById(saved.getId()).isPresent());
 }
}
