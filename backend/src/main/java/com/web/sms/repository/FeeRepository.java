package com.web.sms.repository;
import com.web.sms.entity.Fee;
import com.web.sms.enums.EntityStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;

public interface FeeRepository extends JpaRepository<Fee, Long> {
    Optional<Fee> findByStudentIdAndAcademicYearId(Long studentId, Long academicYearId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Fee f where f.student.id = :studentId and f.academicYear.id = :academicYearId")
    Optional<Fee> findYearFeeForUpdate(Long studentId, Long academicYearId);
    List<Fee> findByStudentId(Long studentId);
    void deleteByStudentId(Long studentId);
    Page<Fee> findByStatus(String status, Pageable pageable);
    
    @Query("SELECT COALESCE(SUM(f.paidAmount), 0) FROM Fee f")
    Long sumTotalPaidAmount();
    Page<Fee> findByAllocationBusIdAndAllocationStatus(Long busId, EntityStatus status, Pageable pageable);
    @Query("select coalesce(sum(f.totalAmount),0) from Fee f where f.allocation.bus.id=:busId and f.allocation.status=com.web.sms.enums.EntityStatus.ACTIVE")
    Long sumRequiredForActiveBus(Long busId);
    @Query("select coalesce(sum(f.paidAmount),0) from Fee f where f.allocation.bus.id=:busId and f.allocation.status=com.web.sms.enums.EntityStatus.ACTIVE")
    Long sumPaidForActiveBus(Long busId);
    @Query("select coalesce(sum(f.totalAmount),0) from Fee f") Long sumTotalExpected();
    long countByPassEligibleTrue();
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Fee f where f.id=:id") Optional<Fee> findByIdForUpdate(Long id);

    /**
     * Server-side search for Admin fee management page.
     * Searches across student roll number, student name, academic year name, and fee status.
     */
    @Query("select f from Fee f where " +
           "(:search is null or :search = '' or " +
           " lower(f.student.rollNumber) like lower(concat('%', :search, '%')) or " +
           " lower(f.student.name) like lower(concat('%', :search, '%')) or " +
           " lower(f.academicYear.yearName) like lower(concat('%', :search, '%')) or " +
           " lower(f.status) like lower(concat('%', :search, '%')))")
    Page<Fee> searchForAdmin(@Param("search") String search, Pageable pageable);

    /** List-based variant used by admin endpoint (no pagination overhead). */
    @Query("select f from Fee f where " +
           "(:search is null or :search = '' or " +
           " lower(f.student.rollNumber) like lower(concat('%', :search, '%')) or " +
           " lower(f.student.name) like lower(concat('%', :search, '%')) or " +
           " lower(f.academicYear.yearName) like lower(concat('%', :search, '%')) or " +
           " lower(f.status) like lower(concat('%', :search, '%')))" +
           " order by f.student.rollNumber asc")
    List<Fee> searchForAdminList(@Param("search") String search);

    /** Historical and current fees for students allocated to the incharge's bus. */
    @Query("select f from Fee f where f.allocation.bus.id=:busId " +
           "and (:academicYearId is null or f.academicYear.id=:academicYearId) " +
           "order by f.academicYear.startDate desc, f.student.rollNumber asc")
    List<Fee> findForIncharge(@Param("busId") Long busId,
                              @Param("academicYearId") Long academicYearId);
}

