package com.capilearnai.ai.domain;

import com.capilearnai.learning.domain.Difficulty;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Turns a language model's JSON answer into validated quiz questions.
 *
 * Expected shape: {"questions":[{"topic","prompt","options":[4 strings],"correctIndex","explanation","difficulty"}]}
 * (a bare array is accepted too). Anything malformed is dropped, never guessed:
 * a question needs a prompt, exactly four distinct non-blank options and a valid correctIndex.
 * Options are shuffled because models tend to put the right answer first.
 */
public final class QuizDraftParser {

    public static final int OPTION_COUNT = 4;
    static final int MAX_PROMPT = 2000;
    static final int MAX_OPTION = 500;
    static final int MAX_TOPIC = 120;

    public record Result(List<DraftQuestion> questions, int rejected) {
    }

    private QuizDraftParser() {
    }

    /**
     * @param root            parsed JSON (Map or List) from the model
     * @param max             maximum questions to keep
     * @param fallbackTopic   topic used when the model gives none
     * @param defaultDifficulty difficulty used when the model gives none or an unknown value
     * @param random          shuffles option order (pass a seeded Random in tests)
     */
    public static Result parse(Object root, int max, String fallbackTopic, Difficulty defaultDifficulty, Random random) {
        List<?> items = extractList(root);
        List<DraftQuestion> accepted = new ArrayList<>();
        Set<String> seenPrompts = new HashSet<>();
        int rejected = 0;
        for (Object item : items) {
            if (accepted.size() >= max) {
                break;
            }
            DraftQuestion q = toQuestion(item, fallbackTopic, defaultDifficulty, random);
            if (q == null || !seenPrompts.add(q.prompt().toLowerCase(Locale.ROOT))) {
                rejected++;
                continue;
            }
            accepted.add(q);
        }
        return new Result(List.copyOf(accepted), rejected);
    }

    private static List<?> extractList(Object root) {
        if (root instanceof List<?> list) {
            return list;
        }
        if (root instanceof Map<?, ?> map) {
            for (String key : List.of("questions", "quiz", "items")) {
                if (map.get(key) instanceof List<?> list) {
                    return list;
                }
            }
        }
        return List.of();
    }

    static DraftQuestion toQuestion(Object item, String fallbackTopic, Difficulty defaultDifficulty, Random random) {
        if (!(item instanceof Map<?, ?> m)) {
            return null;
        }
        String prompt = text(m.get("prompt"), MAX_PROMPT);
        if (prompt == null) {
            prompt = text(m.get("question"), MAX_PROMPT);
        }
        if (prompt == null || !(m.get("options") instanceof List<?> rawOptions) || rawOptions.size() != OPTION_COUNT) {
            return null;
        }
        List<String> options = new ArrayList<>();
        Set<String> distinct = new HashSet<>();
        for (Object o : rawOptions) {
            String option = text(o, MAX_OPTION);
            if (option == null || !distinct.add(option.toLowerCase(Locale.ROOT))) {
                return null;
            }
            options.add(option);
        }
        Integer correct = integer(m.get("correctIndex"));
        if (correct == null) {
            correct = integer(m.get("answerIndex"));
        }
        if (correct == null || correct < 0 || correct >= OPTION_COUNT) {
            return null;
        }
        String explanation = text(m.get("explanation"), MAX_PROMPT);
        String topic = text(m.get("topic"), MAX_TOPIC);
        Difficulty difficulty = difficulty(m.get("difficulty"), defaultDifficulty);

        String correctText = options.get(correct);
        Collections.shuffle(options, random);
        return new DraftQuestion(
                topic == null ? fallbackTopic : topic,
                prompt,
                options,
                options.indexOf(correctText),
                explanation == null ? "The correct answer is: " + correctText : explanation,
                difficulty);
    }

    private static String text(Object value, int max) {
        if (!(value instanceof String s)) {
            return null;
        }
        String trimmed = s.strip();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > max ? trimmed.substring(0, max) : trimmed;
    }

    private static Integer integer(Object value) {
        if (value instanceof Number n) {
            double d = n.doubleValue();
            return d == Math.rint(d) ? (int) d : null;
        }
        if (value instanceof String s) {
            try {
                return Integer.parseInt(s.strip());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    private static Difficulty difficulty(Object value, Difficulty fallback) {
        if (value instanceof String s) {
            try {
                return Difficulty.valueOf(s.strip().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return fallback;
            }
        }
        return fallback;
    }
}
