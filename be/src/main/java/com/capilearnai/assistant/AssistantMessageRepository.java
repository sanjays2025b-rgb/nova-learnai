package com.capilearnai.assistant;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AssistantMessageRepository extends JpaRepository<AssistantMessage, Long> {

    /** Most recent messages first; callers reverse for display. */
    @Query("select m from AssistantMessage m where m.student.id = :studentId and m.courseId = :courseId"
            + " and m.conversationId is null order by m.createdAt desc, m.id desc")
    List<AssistantMessage> findRecent(@Param("studentId") Long studentId, @Param("courseId") Long courseId, Pageable pageable);

    /** Messages of one chat, newest first; callers reverse for display. */
    @Query("select m from AssistantMessage m where m.student.id = :studentId and m.courseId = :courseId"
            + " and m.conversationId = :conversationId order by m.id desc")
    List<AssistantMessage> findConversation(@Param("studentId") Long studentId, @Param("courseId") Long courseId,
                                            @Param("conversationId") String conversationId, Pageable pageable);

    /** The student's most recent chat in a course. */
    @Query("select m.conversationId from AssistantMessage m where m.student.id = :studentId and m.courseId = :courseId"
            + " and m.conversationId is not null order by m.id desc")
    List<String> latestConversationIds(@Param("studentId") Long studentId, @Param("courseId") Long courseId, Pageable pageable);

    @Query("select m from AssistantMessage m where m.id = :id and m.student.id = :studentId")
    Optional<AssistantMessage> findOwned(@Param("id") Long id, @Param("studentId") Long studentId);
}
