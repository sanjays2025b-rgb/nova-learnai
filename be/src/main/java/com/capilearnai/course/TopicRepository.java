package com.capilearnai.course;

import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TopicRepository extends JpaRepository<Topic, Long> {

    @Query("select t from Topic t where t.module.id = :moduleId order by t.name asc")
    List<Topic> findByModule(@Param("moduleId") Long moduleId);

    /**
     * The module's topics as committed right now (a locking read). A plain read inside a transaction can return an
     * older snapshot and miss a topic another job has just created.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select t from Topic t where t.module.id = :moduleId order by t.name asc")
    List<Topic> findByModuleCurrent(@Param("moduleId") Long moduleId);

    @Query("select t from Topic t join fetch t.module m where m.course.id = :courseId order by m.position asc, t.name asc")
    List<Topic> findByCourse(@Param("courseId") Long courseId);

    @Query("select t from Topic t join fetch t.module m join fetch m.course where t.id = :id")
    Optional<Topic> findWithModule(@Param("id") Long id);
}
