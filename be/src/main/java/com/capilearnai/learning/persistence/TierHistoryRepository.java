package com.capilearnai.learning.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TierHistoryRepository extends JpaRepository<TierHistory, Long> {

    @Query("select h from TierHistory h where h.enrollment.id = :enrollmentId order by h.createdAt asc, h.id asc")
    List<TierHistory> findByEnrollment(@Param("enrollmentId") Long enrollmentId);
}
