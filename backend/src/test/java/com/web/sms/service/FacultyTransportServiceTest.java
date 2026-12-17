package com.web.sms.service;
import com.web.sms.dto.request.FacultyTransportRequest;
import com.web.sms.entity.*;
import com.web.sms.enums.*;
import com.web.sms.exception.*;
import com.web.sms.repository.*;
import com.web.sms.security.UserPrincipal;
import org.junit.jupiter.api.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FacultyTransportServiceTest {
 FacultyTransportRepository faculty; BusRepository buses; BoardingPointsRepository points; AcademicYearRepository years;
 BusInchargeAssignmentRepository assignments; BusCapacityService capacity; AuditService audit;FacultyTransportService service;
 AcademicYear active;Bus bus;BoardingPoints point;
 UserPrincipal admin=new UserPrincipal(1L,"admin",null,Role.ADMIN,"Admin","ACTIVE");
 @BeforeEach void setup(){faculty=mock(FacultyTransportRepository.class);buses=mock(BusRepository.class);points=mock(BoardingPointsRepository.class);years=mock(AcademicYearRepository.class);assignments=mock(BusInchargeAssignmentRepository.class);capacity=mock(BusCapacityService.class);audit=mock(AuditService.class);service=new FacultyTransportService(faculty,buses,points,years,assignments,capacity,audit);
 active=new AcademicYear();active.setId(2L);active.setActive(true);when(years.findById(2L)).thenReturn(Optional.of(active));when(years.lockActiveYear()).thenReturn(Optional.of(active));bus=new Bus();bus.setId(10L);bus.setBusNumber("S1");bus.setTotalSeats(20);bus.setStatus(EntityStatus.ACTIVE);when(buses.findAll()).thenReturn(List.of(bus));when(buses.findByIdForUpdate(10L)).thenReturn(Optional.of(bus));point=new BoardingPoints();point.setId(11L);point.setBus(bus);point.setStationName("NIDAMANURU");point.setStatus(EntityStatus.ACTIVE);when(points.findById(11L)).thenReturn(Optional.of(point));
 }
 FacultyTransportRequest request(String status){return new FacultyTransportRequest("EMP1","Faculty One","CSE","Professor","faculty@example.com","9876543210","College campus","","",null,10L,11L,status);}
 @Test void rejectsRegistrationWhenStudentsAndFacultyFillBus(){when(capacity.occupied(10L,2L)).thenReturn(20L);assertThrows(BadRequestException.class,()->service.save(admin,null,2L,request("ACTIVE")));verify(faculty,never()).saveAndFlush(any());}
 @Test void allocatesLastSeatAndRecalculatesCapacity(){when(capacity.occupied(10L,2L)).thenReturn(19L,20L);FacultyTransport saved=service.save(admin,null,2L,request("ACTIVE"));assertEquals("ACTIVE",saved.getStatus());assertEquals(0,bus.getAvailableSeats());var order=inOrder(buses,capacity);order.verify(buses).findByIdForUpdate(10L);order.verify(capacity,times(2)).occupied(10L,2L);}
 @Test void inchargeCannotRegisterOnAnotherBus(){UserPrincipal other=new UserPrincipal(9L,"TCH009",null,Role.INCHARGE,"Other","ACTIVE");when(buses.findByInchargeId(9L)).thenReturn(List.of());assertThrows(ForbiddenException.class,()->service.save(other,null,2L,request("ACTIVE")));verify(faculty,never()).saveAndFlush(any());}
 @Test void rejectsCrossBusBoardingPoint(){Bus other=new Bus();other.setId(99L);point.setBus(other);assertThrows(BadRequestException.class,()->service.save(admin,null,2L,request("ACTIVE")));}
 @Test void historicalRecordsCannotBeEdited(){assertThrows(BadRequestException.class,()->service.save(admin,null,1L,request("ACTIVE")));}
 @Test void rejectsDuplicateEmployeeInSameYear(){when(faculty.existsByEmployeeIdAndAcademicYearId("EMP1",2L)).thenReturn(true);assertThrows(BadRequestException.class,()->service.save(admin,null,2L,request("ACTIVE")));}
 @Test void editingActiveFacultyDoesNotConsumeAnotherSeat(){FacultyTransport current=existing();when(capacity.occupied(10L,2L)).thenReturn(20L);service.save(admin,4L,2L,request("ACTIVE"));assertEquals(0,bus.getAvailableSeats());verify(capacity,times(1)).occupied(10L,2L);}
 @Test void releasingFacultyFreesSeatAndKeepsRecord(){FacultyTransport current=existing();when(capacity.occupied(10L,2L)).thenReturn(19L);service.save(admin,4L,2L,request("INACTIVE"));assertEquals("INACTIVE",current.getStatus());assertEquals(1,bus.getAvailableSeats());verify(faculty,never()).delete(any());}
 FacultyTransport existing(){FacultyTransport f=new FacultyTransport();f.setId(4L);f.setEmployeeId("EMP1");f.setBusId(10L);f.setAcademicYearId(2L);f.setStatus("ACTIVE");when(faculty.findByIdForUpdate(4L)).thenReturn(Optional.of(f));return f;}
}
