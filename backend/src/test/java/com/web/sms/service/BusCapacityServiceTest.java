package com.web.sms.service;
import com.web.sms.entity.*;
import com.web.sms.enums.EntityStatus;
import com.web.sms.repository.*;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class BusCapacityServiceTest {
 @Test void countsStudentsAndFacultyForSameAcademicYear(){var students=mock(TransportAllocationRepository.class);var faculty=mock(FacultyTransportRepository.class);var years=mock(AcademicYearRepository.class);AcademicYear year=new AcademicYear();year.setId(2L);when(years.findByActiveTrue()).thenReturn(Optional.of(year));when(students.countByBusIdAndAcademicYearIdAndStatus(1L,2L,EntityStatus.ACTIVE)).thenReturn(17L);when(faculty.countByBusIdAndAcademicYearIdAndStatus(1L,2L,"ACTIVE")).thenReturn(3L);Bus bus=new Bus();bus.setId(1L);bus.setTotalSeats(50);var service=new BusCapacityService(students,faculty,years);var response=service.response(bus);assertEquals(20,response.getOccupiedSeats());assertEquals(17,response.getStudentCount());assertEquals(3,response.getFacultyCount());assertEquals(30,response.getAvailableSeats());}
 @Test void historicalFacultyDoesNotReduceCurrentCapacity(){var students=mock(TransportAllocationRepository.class);var faculty=mock(FacultyTransportRepository.class);var years=mock(AcademicYearRepository.class);AcademicYear year=new AcademicYear();year.setId(2L);when(years.findByActiveTrue()).thenReturn(Optional.of(year));when(faculty.countByBusIdAndAcademicYearIdAndStatus(1L,1L,"ACTIVE")).thenReturn(10L);var service=new BusCapacityService(students,faculty,years);assertEquals(0,service.occupied(1L));verify(faculty,never()).countByBusIdAndAcademicYearIdAndStatus(1L,1L,"ACTIVE");}
}
