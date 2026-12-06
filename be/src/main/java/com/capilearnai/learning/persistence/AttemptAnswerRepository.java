package com.capilearnai.learning.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AttemptAnswerRepository extends JpaRepository<AttemptAnswer, Long> {

    /** Every answer a student gave in a course, with topic and module for analytics. */
    @Query("""
            select aa from AttemptAnswer aa
            join fetch aa.attempt a
            join fetch a.quiz
            join fetch aa.question q
            join fetch q.topic t
            join fetch t.module
            left join fetch aa.selectedOption
            where a.enrollment.id = :enrollmentId
            order by a.submittedAt asc, q.position asc
            """)
    List<AttemptAnswer> findByEnrollment(@Param("enrollmentId") Long enrollmentId);

    /** Every answer in a course, for per-student topic analysis on the teacher roster. */
    @Query("""
            select aa from AttemptAnswer aa
            join fetch aa.attempt a
            join fetch aa.question q
            join fetch q.topic t
            join fetch t.module
            where a.enrollment.course.id = :courseId
            """)
    List<AttemptAnswer> findByCourse(@Param("courseId") Long courseId);

    @Query("""
            select aa from AttemptAnswer aa
            join fetch aa.question q
            join fetch q.topic
            left join fetch aa.selectedOption
            where aa.attempt.id = :attemptId
            order by q.position asc
            """)
    List<AttemptAnswer> findByAttempt(@Param("attemptId") Long attemptId);
}
