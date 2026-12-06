package com.capilearnai.course;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface QuestionRepository extends JpaRepository<Question, Long> {

    /** Questions of a quiz with their options and topic, in one query. */
    @Query("""
            select distinct q from Question q
            join fetch q.topic
            left join fetch q.options
            where q.quiz.id = :quizId
            """)
    List<Question> findByQuizWithOptions(@Param("quizId") Long quizId);

    @Query("""
            select distinct q from Question q
            join fetch q.quiz
            join fetch q.topic
            left join fetch q.options
            where q.id in :ids
            """)
    List<Question> findByIdsWithOptions(@Param("ids") List<Long> ids);
}
