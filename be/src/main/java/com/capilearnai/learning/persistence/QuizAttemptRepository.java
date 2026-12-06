package com.capilearnai.learning.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface QuizAttemptRepository extends JpaRepository<QuizAttempt, Long> {

    /** Derived query: student.id and quiz.id. */
    boolean existsByStudentIdAndQuizId(Long studentId, Long quizId);

    @Query("""
            select a from QuizAttempt a
            join fetch a.quiz q
            join fetch q.module
            where a.enrollment.id = :enrollmentId
            order by a.submittedAt asc, a.id asc
            """)
    List<QuizAttempt> findByEnrollment(@Param("enrollmentId") Long enrollmentId);

    boolean existsByQuizId(Long quizId);

    @Query("select count(a) from QuizAttempt a where a.quiz.id = :quizId")
    long countByQuiz(@Param("quizId") Long quizId);

    /** All attempts in a course (teacher roster). */
    @Query("""
            select a from QuizAttempt a
            join fetch a.quiz q
            join fetch q.module
            where a.enrollment.course.id = :courseId
            order by a.submittedAt asc, a.id asc
            """)
    List<QuizAttempt> findByCourse(@Param("courseId") Long courseId);

    /**
     * Loads an attempt only if it belongs to the given student. Attempts of other
     * students are indistinguishable from attempts that don't exist.
     */
    @Query("""
            select a from QuizAttempt a
            join fetch a.quiz q
            join fetch q.module m
            join fetch m.course
            join fetch a.enrollment
            where a.id = :attemptId and a.student.id = :studentId
            """)
    Optional<QuizAttempt> findOwned(@Param("attemptId") Long attemptId, @Param("studentId") Long studentId);
}
