package com.capilearnai.learning.domain;

/** State of a student's AI-adapted module. */
public enum PersonalizationStatus {
    PENDING,
    GENERATING,
    READY,
    FAILED;

    public boolean inFlight() {
        return this == PENDING || this == GENERATING;
    }
}
