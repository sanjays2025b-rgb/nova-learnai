package com.capilearnai.assistant.domain;

public enum AssistantMode {
    /** Explain a topic, adapted to the learner's tier. Requires a topic. */
    EXPLAIN_TOPIC,
    /** Generate practice questions on a topic. Requires a topic. */
    PRACTICE_QUESTIONS,
    /** Explain the incorrect answers of one of the learner's attempts. Requires an attempt. */
    EXPLAIN_MISTAKES,
    /** Summarise knowledge gaps from the learner's real topic performance. */
    KNOWLEDGE_GAPS,
    /** Recommend what to study next. */
    STUDY_NEXT,
    /** Free-form question. */
    GENERAL
}
