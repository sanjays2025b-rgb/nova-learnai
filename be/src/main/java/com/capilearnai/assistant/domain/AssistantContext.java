package com.capilearnai.assistant.domain;

import com.capilearnai.assistant.domain.LearnerSnapshot.Mistake;
import com.capilearnai.assistant.domain.LearnerSnapshot.TopicMaterial;

import java.util.List;

/**
 * One assistant request with all the grounding data it may use.
 *
 * @param topic          material for EXPLAIN_TOPIC / PRACTICE_QUESTIONS, otherwise null
 * @param focusMistakes  the incorrect answers of the selected attempt for EXPLAIN_MISTAKES, otherwise empty
 */
public record AssistantContext(AssistantMode mode, String message, LearnerSnapshot learner,
                               TopicMaterial topic, List<Mistake> focusMistakes) {
    public AssistantContext {
        focusMistakes = focusMistakes == null ? List.of() : List.copyOf(focusMistakes);
        message = message == null ? "" : message.trim();
    }
}
