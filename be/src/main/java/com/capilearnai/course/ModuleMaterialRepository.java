package com.capilearnai.course;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ModuleMaterialRepository extends JpaRepository<ModuleMaterial, Long> {

    @Query("select m from ModuleMaterial m where m.module.id = :moduleId order by m.position asc, m.id asc")
    List<ModuleMaterial> findByModule(@Param("moduleId") Long moduleId);

    @Query("select m from ModuleMaterial m join fetch m.module where m.module.course.id = :courseId order by m.module.position asc, m.position asc, m.id asc")
    List<ModuleMaterial> findByCourse(@Param("courseId") Long courseId);

    @Query("select m from ModuleMaterial m join fetch m.module mo join fetch mo.course c join fetch c.teacher where m.id = :id")
    Optional<ModuleMaterial> findWithCourse(@Param("id") Long id);

    @Query("select coalesce(max(m.position), 0) from ModuleMaterial m where m.module.id = :moduleId")
    int maxPosition(@Param("moduleId") Long moduleId);
}
