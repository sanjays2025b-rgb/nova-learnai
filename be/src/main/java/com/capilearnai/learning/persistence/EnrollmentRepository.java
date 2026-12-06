package com.capilearnai.learning.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {

    @Query("select e from Enrollment e join fetch e.course join fetch e.student where e.student.id = :studentId and e.course.id = :courseId")
    Optional<Enrollment> findByStudentAndCourse(@Param("studentId") Long studentId, @Param("courseId") Long courseId);

    /**
     * Locks the enrollment row for the rest of the transaction. Quiz submissions take this
     * lock so a student's concurrent submissions are processed one at a time, keeping the
     * cumulative score and classification consistent.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Enrollment e where e.student.id = :studentId and e.course.id = :courseId")
    Optional<Enrollment> findForUpdate(@Param("studentId") Long studentId, @Param("courseId") Long courseId);

    @Query("select e from Enrollment e join fetch e.course c join fetch c.teacher where e.student.id = :studentId order by e.enrolledAt desc")
    List<Enrollment> findByStudent(@Param("studentId") Long studentId);

    @Query("select e from Enrollment e join fetch e.student where e.course.id = :courseId order by e.enrolledAt asc")
    List<Enrollment> findByCourse(@Param("courseId") Long courseId);

    @Query("select e from Enrollment e join fetch e.student join fetch e.course where e.course.id = :courseId and e.student.id = :studentId")
    Optional<Enrollment> findInCourse(@Param("courseId") Long courseId, @Param("studentId") Long studentId);

    @Query("select count(e) from Enrollment e where e.course.id = :courseId")
    long countByCourse(@Param("courseId") Long courseId);
}
