package com.capilearnai.ai.domain;

import com.capilearnai.learning.domain.Difficulty;

import java.util.List;

/** A validated multiple-choice question produced by the AI (or edited by a teacher). */
public record DraftQuestion(String topic, String prompt, List<String> options, int correctIndex,
                            String explanation, Difficulty difficulty) {
    public DraftQuestion {
        options = List.copyOf(options);
        if (correctIndex < 0 || correctIndex >= options.size()) {
            throw new IllegalArgumentException("correctIndex out of range");
        }
    }

    public String correctOption() {
        return options.get(correctIndex);
    }
}
