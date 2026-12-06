package com.capilearnai.course;

import com.capilearnai.learning.domain.GenerationState;
import com.capilearnai.learning.domain.QuizKind;
import com.capilearnai.learning.domain.QuizStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface QuizRepository extends JpaRepository<Quiz, Long> {

    /** Every quiz a student may see in a course: published teacher quizzes plus their own special quizzes. */
    @Query("""
            select q from Quiz q join fetch q.module m
            where m.course.id = :courseId and q.status = :published
              and (q.enrollment is null or q.enrollment.id = :enrollmentId)
            order by m.position asc, q.kind asc, q.position asc, q.id asc
            """)
    List<Quiz> findVisibleToEnrollment(@Param("courseId") Long courseId, @Param("enrollmentId") Long enrollmentId,
                                       @Param("published") QuizStatus published);

    /** Teacher quizzes (BASELINE / CHECKPOINT, any status) of a course. */
    @Query("""
            select q from Quiz q join fetch q.module m
            where m.course.id = :courseId and q.kind <> :special
            order by m.position asc, q.position asc, q.id asc
            """)
    List<Quiz> findTeacherQuizzesByCourse(@Param("courseId") Long courseId, @Param("special") QuizKind special);

    @Query("""
            select q from Quiz q join fetch q.module m join fetch m.course c join fetch c.teacher
            left join fetch q.enrollment
            where q.id = :id
            """)
    Optional<Quiz> findWithCourse(@Param("id") Long id);

    @Query("""
            select q from Quiz q join fetch q.module m
            where q.enrollment.id = :enrollmentId
            order by m.position asc, q.position asc, q.id asc
            """)
    List<Quiz> findSpecialByEnrollment(@Param("enrollmentId") Long enrollmentId);

    /** Every student's AI special quizzes in a course (marks portal). */
    @Query("""
            select q from Quiz q join fetch q.module m
            where m.course.id = :courseId and q.enrollment is not null
            order by m.position asc, q.position asc, q.id asc
            """)
    List<Quiz> findSpecialByCourse(@Param("courseId") Long courseId);

    @Query("select q from Quiz q where q.enrollment.id = :enrollmentId and q.module.id = :moduleId order by q.position asc")
    List<Quiz> findSpecialByEnrollmentAndModule(@Param("enrollmentId") Long enrollmentId, @Param("moduleId") Long moduleId);

    @Query("select coalesce(max(q.position), 0) from Quiz q where q.module.id = :moduleId and q.enrollment is null")
    int maxTeacherPosition(@Param("moduleId") Long moduleId);

    @Query("select coalesce(max(q.position), 0) from Quiz q where q.enrollment.id = :enrollmentId and q.module.id = :moduleId")
    int maxSpecialPosition(@Param("enrollmentId") Long enrollmentId, @Param("moduleId") Long moduleId);

    /** Drafting jobs interrupted by a server restart can never finish; mark them failed. */
    @Modifying
    @Query("update Quiz q set q.generation = :failed, q.generationError = :error where q.generation = :generating")
    int failInterruptedGeneration(@Param("generating") GenerationState generating, @Param("failed") GenerationState failed,
                                  @Param("error") String error);

    /** Number of questions per quiz in a course: rows of [quizId, count]. */
    @Query("select q.quiz.id, count(q) from Question q where q.quiz.module.course.id = :courseId group by q.quiz.id")
    List<Object[]> countQuestionsByQuiz(@Param("courseId") Long courseId);
}
