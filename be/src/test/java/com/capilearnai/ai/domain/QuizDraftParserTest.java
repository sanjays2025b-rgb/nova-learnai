package com.capilearnai.ai.domain;

import com.capilearnai.ai.domain.QuizDraftParser.Result;
import com.capilearnai.learning.domain.Difficulty;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class QuizDraftParserTest {

    private static Map<String, Object> q(String prompt, List<String> options, Object correctIndex) {
        Map<String, Object> m = new HashMap<>();
        m.put("prompt", prompt);
        m.put("options", options);
        m.put("correctIndex", correctIndex);
        m.put("explanation", "Because.");
        m.put("topic", "Photosynthesis");
        m.put("difficulty", "hard");
        return m;
    }

    private static Result parse(Object root, int max) {
        return QuizDraftParser.parse(root, max, "Module topic", Difficulty.MEDIUM, new Random(42));
    }

    @Test
    void acceptsWellFormedQuestionsAndKeepsTheCorrectAnswerAfterShuffling() {
        Map<String, Object> root = Map.of("questions", List.of(
                q("Where does photosynthesis happen?", List.of("Chloroplast", "Nucleus", "Ribosome", "Vacuole"), 0)));
        Result result = parse(root, 5);

        assertThat(result.rejected()).isZero();
        assertThat(result.questions()).hasSize(1);
        var question = result.questions().get(0);
        assertThat(question.correctOption()).isEqualTo("Chloroplast");
        assertThat(question.options()).containsExactlyInAnyOrder("Chloroplast", "Nucleus", "Ribosome", "Vacuole");
        assertThat(question.difficulty()).isEqualTo(Difficulty.HARD);
        assertThat(question.topic()).isEqualTo("Photosynthesis");
    }

    @Test
    void shufflingSpreadsCorrectAnswersAcrossPositions() {
        List<Object> items = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            items.add(q("Question " + i + "?", List.of("Right " + i, "Wrong A", "Wrong B", "Wrong C"), 0));
        }
        Set<Integer> positions = new HashSet<>();
        parse(items, 20).questions().forEach(question -> positions.add(question.correctIndex()));
        assertThat(positions.size()).isGreaterThanOrEqualTo(3);
    }

    @Test
    void rejectsMalformedQuestions() {
        List<Object> items = List.of(
                q("Three options?", List.of("A", "B", "C"), 0),
                q("Duplicate options?", List.of("A", "a", "B", "C"), 0),
                q("Index out of range?", List.of("A", "B", "C", "D"), 4),
                q("Missing index?", List.of("A", "B", "C", "D"), null),
                q("  ", List.of("A", "B", "C", "D"), 0),
                "not an object",
                q("Valid?", List.of("A", "B", "C", "D"), 2),
                q("valid?", List.of("E", "F", "G", "H"), 1)); // duplicate prompt, case-insensitive
        Result result = parse(items, 10);
        assertThat(result.questions()).extracting(DraftQuestion::prompt).containsExactly("Valid?");
        assertThat(result.rejected()).isEqualTo(7);
    }

    @Test
    void fillsDefaultsAndAcceptsStringIndex() {
        Map<String, Object> m = new HashMap<>();
        m.put("question", "What absorbs light?");
        m.put("options", List.of("Chlorophyll", "Glucose", "Water", "Oxygen"));
        m.put("answerIndex", "0");
        m.put("difficulty", "impossible");
        Result result = parse(List.of(m), 5);

        assertThat(result.questions()).hasSize(1);
        var question = result.questions().get(0);
        assertThat(question.topic()).isEqualTo("Module topic");
        assertThat(question.difficulty()).isEqualTo(Difficulty.MEDIUM);
        assertThat(question.explanation()).contains("Chlorophyll");
        assertThat(question.correctOption()).isEqualTo("Chlorophyll");
    }

    @Test
    void stopsAtMaximumAndHandlesUnexpectedShapes() {
        List<Object> items = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            items.add(q("Q" + i + "?", List.of("A", "B", "C", "D"), 1));
        }
        assertThat(parse(Map.of("quiz", items), 3).questions()).hasSize(3);
        assertThat(parse(Map.of("other", items), 3).questions()).isEmpty();
        assertThat(parse("just text", 3).questions()).isEmpty();
        assertThat(parse(null, 3).questions()).isEmpty();
    }
}
