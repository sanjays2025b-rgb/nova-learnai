package com.capilearnai.course;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CourseRepository extends JpaRepository<Course, Long> {

    @Query("select c from Course c where c.teacher.id = :teacherId order by c.createdAt desc")
    List<Course> findByTeacher(@Param("teacherId") Long teacherId);

    /** Loads a course only when it belongs to the given teacher; other teachers' courses look missing. */
    @Query("select c from Course c join fetch c.teacher where c.id = :id and c.teacher.id = :teacherId")
    Optional<Course> findOwned(@Param("id") Long id, @Param("teacherId") Long teacherId);

    boolean existsByTeacherIdAndSubjectCode(Long teacherId, String subjectCode);

    boolean existsByTeacherIdAndSubjectCodeAndIdNot(Long teacherId, String subjectCode, Long id);

    @Query("select c from Course c join fetch c.teacher t where t.teacherCode = :teacherCode and c.subjectCode = :subjectCode")
    Optional<Course> findByCodes(@Param("teacherCode") String teacherCode, @Param("subjectCode") String subjectCode);

    /** A teacher's courses that students can join, for the course picker. */
    @Query("select c from Course c where c.teacher.id = :teacherId and c.published = true order by c.subjectCode")
    List<Course> findPublishedByTeacher(@Param("teacherId") Long teacherId);

    @Query("select c from Course c join fetch c.teacher where c.id = :id")
    Optional<Course> findWithTeacher(@Param("id") Long id);
}
