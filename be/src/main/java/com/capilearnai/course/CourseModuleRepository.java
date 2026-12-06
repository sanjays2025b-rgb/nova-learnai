package com.capilearnai.course;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CourseModuleRepository extends JpaRepository<CourseModule, Long> {

    @Query("select m from CourseModule m where m.course.id = :courseId order by m.position asc")
    List<CourseModule> findByCourse(@Param("courseId") Long courseId);

    @Query("select m from CourseModule m join fetch m.course c join fetch c.teacher where m.id = :id")
    Optional<CourseModule> findWithCourse(@Param("id") Long id);

    /** Locks a module row for the rest of the transaction (serialises topic creation in that module). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from CourseModule m where m.id = :id")
    Optional<CourseModule> lockById(@Param("id") Long id);
}
