package com.web.sms.repository;

import com.web.sms.entity.BusInchargeAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface BusInchargeAssignmentRepository extends JpaRepository<BusInchargeAssignment,Long> {
    Optional<BusInchargeAssignment> findByBusIdAndAcademicYearIdAndStatus(Long busId,Long academicYearId,String status);
    Optional<BusInchargeAssignment> findByBusIdAndInchargeIdAndAcademicYearId(Long busId,Long inchargeId,Long academicYearId);
    Optional<BusInchargeAssignment> findFirstByInchargeIdAndAcademicYearIdOrderByAssignedAtDesc(Long inchargeId,Long academicYearId);
    Optional<BusInchargeAssignment> findFirstByBusIdAndAcademicYearIdOrderByAssignedAtDesc(Long busId,Long academicYearId);
    List<BusInchargeAssignment> findByBusIdAndStatus(Long busId,String status);
    List<BusInchargeAssignment> findByInchargeId(Long inchargeId);

    @Modifying
    @Query("""
            update BusInchargeAssignment a set a.status = 'ENDED', a.endedAt = :closedAt
            where a.academicYear.id <> :newYearId and a.status = 'ACTIVE'
            """)
    int closePastAssignments(Long newYearId, LocalDateTime closedAt);

    @Modifying
    @Query(value = """
            insert into bus_incharge_assignment
                (bus_id, incharge_id, academic_year_id, assigned_at, status, assigned_by)
            select b.id, i.id, :newYearId, :assignedAt, 'ACTIVE', 'ACADEMIC_YEAR_ROLLOVER'
            from bus b join incharge i on i.id = b.incharge_id
            where b.status = 'ACTIVE' and i.status = 'ACTIVE'
            """, nativeQuery = true)
    int copyCurrentBusAssignments(Long newYearId, LocalDateTime assignedAt);
}
