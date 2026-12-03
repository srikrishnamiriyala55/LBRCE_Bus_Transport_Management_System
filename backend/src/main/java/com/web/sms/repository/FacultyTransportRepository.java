package com.web.sms.repository;
import com.web.sms.entity.FacultyTransport;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface FacultyTransportRepository extends JpaRepository<FacultyTransport,Long> {
 @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
 @org.springframework.data.jpa.repository.Query("select f from FacultyTransport f where f.id=:id")
 java.util.Optional<FacultyTransport> findByIdForUpdate(Long id);
 long countByBusIdAndAcademicYearIdAndStatus(Long busId,Long yearId,String status);
 long countByAcademicYearIdAndStatus(Long yearId,String status);
 boolean existsByEmployeeIdAndAcademicYearId(String employeeId,Long yearId);
 List<FacultyTransport> findByAcademicYearIdOrderByNameAsc(Long yearId);
 List<FacultyTransport> findByAcademicYearIdAndBusIdInOrderByNameAsc(Long yearId, java.util.Collection<Long> busIds);
}
