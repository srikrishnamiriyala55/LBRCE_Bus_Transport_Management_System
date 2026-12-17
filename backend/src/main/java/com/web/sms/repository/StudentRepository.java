package com.web.sms.repository;
import com.web.sms.entity.Student;
import com.web.sms.dto.response.TransportReportRow;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

import java.util.Optional;

public interface StudentRepository extends JpaRepository<Student, Long> {
    Optional<Student> findByRollNumber(String rollNumber);
    Optional<Student> findByEmail(String email);
    Optional<Student> findByPhoneNumber(String phoneNumber);
    Page<Student> findByBranch(String branch, Pageable pageable);
    Page<Student> findByStatus(String status, Pageable pageable);
    Page<Student> findByNameContainingIgnoreCase(String name, Pageable pageable);
    
    @Query("SELECT s FROM Student s WHERE " +
           "(:search IS NULL OR :search = '' OR LOWER(s.name) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(s.rollNumber) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(s.email) LIKE LOWER(CONCAT('%', :search, '%')) OR s.phoneNumber LIKE CONCAT('%', :search, '%') OR LOWER(s.branch) LIKE LOWER(CONCAT('%', :search, '%')) OR CAST(s.year AS string) LIKE CONCAT('%', :search, '%') OR CAST(s.semester AS string) LIKE CONCAT('%', :search, '%') OR LOWER(s.status) LIKE LOWER(CONCAT('%', :search, '%'))) AND " +
           "(:branch IS NULL OR :branch = '' OR s.branch = :branch)")
    Page<Student> searchStudents(@Param("search") String search, @Param("branch") String branch, Pageable pageable);

    boolean existsByRollNumber(String rollNumber);
    boolean existsByEmail(String email);
    boolean existsByEmailAndIdNot(String email, Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Student s where s.id=:id")
    Optional<Student> findByIdForUpdate(@Param("id") Long id);

    @Query(value="""
        SELECT s.id AS studentDbId, s.student_id AS rollNumber, s.name AS studentName,
          sad.branch AS department, sad.study_year AS studyYear, sad.semester AS semester, s.status AS accountStatus,
          b.bus_number AS busNumber, bp.station_name AS boardingPoint,
          COALESCE(f.total_amount,0) AS totalAmount, COALESCE(f.paid_amount,0) AS paidAmount,
          GREATEST(COALESCE(f.total_amount,0)-COALESCE(f.paid_amount,0),0) AS remainingAmount,
          CASE WHEN f.id IS NULL THEN 'NOT_ASSIGNED' WHEN COALESCE(f.paid_amount,0)=0 THEN 'UNPAID'
               WHEN COALESCE(f.paid_amount,0)>=f.total_amount THEN 'PAID' ELSE 'PARTIALLY_PAID' END AS paymentStatus,
          ba.status AS applicationStatus, tr.status AS transferStatus
        FROM student s
        JOIN student_academic_details sad ON sad.student_id=s.id AND sad.academic_year_id=:academicYearId
        LEFT JOIN transport_allocation ta ON ta.id=(SELECT MAX(ta2.id) FROM transport_allocation ta2 WHERE ta2.student_id=s.id AND ta2.academic_year_id=:academicYearId)
        LEFT JOIN bus b ON b.id=ta.bus_id
        LEFT JOIN boarding_points bp ON bp.id=ta.boarding_point_id
        LEFT JOIN fee f ON f.student_id=s.id AND f.academic_year_id=:academicYearId AND (:actor IS NULL OR f.allocation_id=ta.id)
        LEFT JOIN bus_application ba ON ba.id=(SELECT MAX(ba2.id) FROM bus_application ba2 WHERE ba2.student_id=s.id AND ba2.academic_year_id=:academicYearId AND (:actor IS NULL OR ba2.bus_id=ta.bus_id))
        LEFT JOIN transfer_request tr ON tr.id=(SELECT MAX(tr2.id) FROM transfer_request tr2 WHERE tr2.student_id=s.id AND tr2.academic_year_id=:academicYearId AND (:actor IS NULL OR ta.bus_id IN (tr2.current_bus_id,tr2.requested_bus_id)))
        WHERE (:scopeBusId IS NULL OR b.id=:scopeBusId)
          AND (:actor IS NULL OR EXISTS (
              SELECT 1 FROM bus_incharge_assignment h JOIN academic_year ay ON ay.id=h.academic_year_id
              WHERE h.incharge_id=:actor AND h.academic_year_id=:academicYearId AND h.bus_id=ta.bus_id
                AND ((ay.active=TRUE AND h.status='ACTIVE' AND h.ended_at IS NULL AND b.incharge_id=:actor)
                  OR (ay.active=FALSE AND (ta.allocated_at>=h.assigned_at OR h.assigned_by IN ('MIGRATION','ROLLOVER_BACKFILL'))
                    AND (h.ended_at IS NULL OR ta.allocated_at<=h.ended_at)))))
          AND (:busNumber IS NULL OR LOWER(b.bus_number) LIKE LOWER(CONCAT('%',:busNumber,'%')))
          AND (:name IS NULL OR LOWER(s.name) LIKE LOWER(CONCAT('%',:name,'%')))
          AND (:rollNumber IS NULL OR LOWER(s.student_id) LIKE LOWER(CONCAT('%',:rollNumber,'%')))
          AND (:studyYear IS NULL OR sad.study_year=:studyYear) AND (:semester IS NULL OR sad.semester=:semester)
          AND (:department IS NULL OR LOWER(sad.branch)=LOWER(:department))
          AND (:accountStatus IS NULL OR UPPER(s.status)=UPPER(:accountStatus))
          AND (:applicationStatus IS NULL OR ba.status=:applicationStatus)
          AND (:transferStatus IS NULL OR tr.status=:transferStatus)
          AND (:paymentStatus IS NULL OR
              (:paymentStatus='PAID' AND f.id IS NOT NULL AND COALESCE(f.paid_amount,0)>=f.total_amount) OR
              (:paymentStatus='UNPAID' AND (f.id IS NULL OR COALESCE(f.paid_amount,0)=0)) OR
              (:paymentStatus='PARTIALLY_PAID' AND COALESCE(f.paid_amount,0)>0 AND COALESCE(f.paid_amount,0)<f.total_amount) OR
              (:paymentStatus='PENDING' AND f.id IS NOT NULL AND COALESCE(f.paid_amount,0)<f.total_amount))
          AND (:minimumRemaining IS NULL OR GREATEST(COALESCE(f.total_amount,0)-COALESCE(f.paid_amount,0),0)>=:minimumRemaining)
        ORDER BY s.student_id, s.id
        """, countQuery="""
        SELECT COUNT(*) FROM student s
        JOIN student_academic_details sad ON sad.student_id=s.id AND sad.academic_year_id=:academicYearId
        LEFT JOIN transport_allocation ta ON ta.id=(SELECT MAX(ta2.id) FROM transport_allocation ta2 WHERE ta2.student_id=s.id AND ta2.academic_year_id=:academicYearId)
        LEFT JOIN bus b ON b.id=ta.bus_id LEFT JOIN fee f ON f.student_id=s.id AND f.academic_year_id=:academicYearId AND (:actor IS NULL OR f.allocation_id=ta.id)
        LEFT JOIN bus_application ba ON ba.id=(SELECT MAX(ba2.id) FROM bus_application ba2 WHERE ba2.student_id=s.id AND ba2.academic_year_id=:academicYearId AND (:actor IS NULL OR ba2.bus_id=ta.bus_id))
        LEFT JOIN transfer_request tr ON tr.id=(SELECT MAX(tr2.id) FROM transfer_request tr2 WHERE tr2.student_id=s.id AND tr2.academic_year_id=:academicYearId AND (:actor IS NULL OR ta.bus_id IN (tr2.current_bus_id,tr2.requested_bus_id)))
        WHERE (:scopeBusId IS NULL OR b.id=:scopeBusId)
          AND (:actor IS NULL OR EXISTS (
              SELECT 1 FROM bus_incharge_assignment h JOIN academic_year ay ON ay.id=h.academic_year_id
              WHERE h.incharge_id=:actor AND h.academic_year_id=:academicYearId AND h.bus_id=ta.bus_id
                AND ((ay.active=TRUE AND h.status='ACTIVE' AND h.ended_at IS NULL AND b.incharge_id=:actor)
                  OR (ay.active=FALSE AND (ta.allocated_at>=h.assigned_at OR h.assigned_by IN ('MIGRATION','ROLLOVER_BACKFILL'))
                    AND (h.ended_at IS NULL OR ta.allocated_at<=h.ended_at)))))
          AND (:busNumber IS NULL OR LOWER(b.bus_number) LIKE LOWER(CONCAT('%',:busNumber,'%')))
          AND (:name IS NULL OR LOWER(s.name) LIKE LOWER(CONCAT('%',:name,'%')))
          AND (:rollNumber IS NULL OR LOWER(s.student_id) LIKE LOWER(CONCAT('%',:rollNumber,'%')))
          AND (:studyYear IS NULL OR sad.study_year=:studyYear) AND (:semester IS NULL OR sad.semester=:semester)
          AND (:department IS NULL OR LOWER(sad.branch)=LOWER(:department)) AND (:accountStatus IS NULL OR UPPER(s.status)=UPPER(:accountStatus))
          AND (:applicationStatus IS NULL OR ba.status=:applicationStatus) AND (:transferStatus IS NULL OR tr.status=:transferStatus)
          AND (:paymentStatus IS NULL OR (:paymentStatus='PAID' AND f.id IS NOT NULL AND COALESCE(f.paid_amount,0)>=f.total_amount) OR (:paymentStatus='UNPAID' AND (f.id IS NULL OR COALESCE(f.paid_amount,0)=0)) OR (:paymentStatus='PARTIALLY_PAID' AND COALESCE(f.paid_amount,0)>0 AND COALESCE(f.paid_amount,0)<f.total_amount) OR (:paymentStatus='PENDING' AND f.id IS NOT NULL AND COALESCE(f.paid_amount,0)<f.total_amount))
          AND (:minimumRemaining IS NULL OR GREATEST(COALESCE(f.total_amount,0)-COALESCE(f.paid_amount,0),0)>=:minimumRemaining)
        """, nativeQuery=true)
    Page<TransportReportRow> transportReport(@Param("academicYearId") Long academicYearId,@Param("actor") Long actor,@Param("scopeBusId") Long scopeBusId,@Param("busNumber") String busNumber,
      @Param("name") String name,@Param("rollNumber") String rollNumber,@Param("studyYear") Integer studyYear,
      @Param("semester") Integer semester,@Param("paymentStatus") String paymentStatus,@Param("accountStatus") String accountStatus,
      @Param("applicationStatus") String applicationStatus,@Param("transferStatus") String transferStatus,
      @Param("department") String department,@Param("minimumRemaining") Long minimumRemaining,Pageable pageable);
}
