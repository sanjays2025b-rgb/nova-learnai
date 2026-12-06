package com.capilearnai.learning.domain;

/** How a question is answered. */
public enum QuestionKind {
    /** Pick one option. */
    CHOICE,
    /** Write Python code that must pass the question's tests (run in the student's browser). */
    CODE
}
