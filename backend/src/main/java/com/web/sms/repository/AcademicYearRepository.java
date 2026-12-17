package com.web.sms.repository;
import com.web.sms.entity.AcademicYear;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;

public interface AcademicYearRepository extends JpaRepository<AcademicYear, Long> {
    Optional<AcademicYear> findByYearName(String yearName);
    Optional<AcademicYear> findByActiveTrue();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select y from AcademicYear y order by y.id")
    List<AcademicYear> lockYearsForRollover();

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select y from AcademicYear y where y.active = true")
    Optional<AcademicYear> lockActiveYear();
}
