package com.capilearnai.learning.persistence;

import com.capilearnai.learning.domain.PersonalizationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PersonalizedModuleRepository extends JpaRepository<PersonalizedModule, Long> {

    @Query("select p from PersonalizedModule p where p.enrollment.id = :enrollmentId")
    List<PersonalizedModule> findByEnrollment(@Param("enrollmentId") Long enrollmentId);

    @Query("select p from PersonalizedModule p where p.enrollment.id = :enrollmentId and p.module.id = :moduleId")
    Optional<PersonalizedModule> findByEnrollmentAndModule(@Param("enrollmentId") Long enrollmentId, @Param("moduleId") Long moduleId);

    /** Locks the row, so two workers can never both claim the same job. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select p from PersonalizedModule p
            join fetch p.enrollment e join fetch e.course join fetch e.student
            join fetch p.module
            where p.id = :id
            """)
    Optional<PersonalizedModule> findForGeneration(@Param("id") Long id);

    /** Jobs interrupted by a server restart can never finish; mark them failed so students can retry. */
    @Modifying
    @Query("update PersonalizedModule p set p.status = :failed, p.error = :error where p.status in :inFlight")
    int failInFlight(@Param("inFlight") Collection<PersonalizationStatus> inFlight,
                     @Param("failed") PersonalizationStatus failed, @Param("error") String error);
}
