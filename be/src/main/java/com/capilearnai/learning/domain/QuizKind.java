package com.capilearnai.learning.domain;

public enum QuizKind {
    /** Module 1 quiz written/approved by the teacher; every student takes it. Drives classification. */
    BASELINE,
    /** Module 2-5 quiz written/approved by the teacher; every student takes it. */
    CHECKPOINT,
    /** AI-generated quiz for one student, matched to their level and weak topics (modules 2-5). */
    SPECIAL
}
