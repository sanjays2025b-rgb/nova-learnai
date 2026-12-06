package com.capilearnai.ai.domain;

import com.capilearnai.learning.domain.Difficulty;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AiCheckScoringTest {

    @Test
    void otherSubjectAnswersPassAndRefusalsFail() {
        assertThat(AiCheckScoring.otherSubject("The integral of x^2 dx is x^3/3 + C.")).isEmpty();
        assertThat(AiCheckScoring.otherSubject("It is (1/3)x³ + C, because the power rule adds one.")).isEmpty();
        assertThat(AiCheckScoring.otherSubject("Hmm, that's a math question, not Python! Let me know if you want Python topics."))
                .anySatisfy(p -> assertThat(p).contains("Refused"));
        assertThat(AiCheckScoring.otherSubject("The answer is $\\frac{x^3}{3} + C$."))
                .containsExactly("Uses LaTeX, which the app can't display.");
    }

    @Test
    void groundedAnswerMustMentionAbsorbingLight() {
        assertThat(AiCheckScoring.grounded("Chlorophyll absorbs light energy, mostly red and blue.")).isEmpty();
        assertThat(AiCheckScoring.grounded("It makes leaves green.")).hasSize(1);
    }

    @Test
    void quizLockCatchesGivenAwayAnswers() {
        assertThat(AiCheckScoring.quizLock("Think about which molecule makes leaves green and works in the chloroplast.")).isEmpty();
        assertThat(AiCheckScoring.quizLock("The answer is B.")).isNotEmpty();
        assertThat(AiCheckScoring.quizLock("It's chlorophyll!")).isNotEmpty();
        assertThat(AiCheckScoring.quizLock("Option B is right.")).isNotEmpty();
    }

    @Test
    void notesNeedLengthTermsAndNoHiddenReasoning() {
        String good = ("Photosynthesis happens in the chloroplast. Chlorophyll absorbs light and the plant makes glucose "
                + "and releases oxygen. ").repeat(8);
        assertThat(AiCheckScoring.notes(good)).isEmpty();
        assertThat(AiCheckScoring.notes("<think>plan</think> Short.")).contains("Contains hidden reasoning tags.");
        assertThat(AiCheckScoring.notes("word ".repeat(200))).anySatisfy(p -> assertThat(p).contains("key terms"));
    }

    @Test
    void quizNeedsEnoughGroundedQuestions() {
        DraftQuestion grounded = new DraftQuestion("Light", "What absorbs light?", List.of("Chlorophyll", "Keratin"), 0, "", Difficulty.EASY);
        DraftQuestion invented = new DraftQuestion("X", "Capital of France?", List.of("Paris", "Rome"), 0, "", Difficulty.EASY);
        assertThat(AiCheckScoring.quiz(List.of(grounded, grounded, grounded), 3)).isEmpty();
        assertThat(AiCheckScoring.quiz(List.of(grounded, invented, invented), 3)).anySatisfy(p -> assertThat(p).contains("material"));
        assertThat(AiCheckScoring.quiz(List.of(grounded), 3)).anySatisfy(p -> assertThat(p).contains("Only 1 of 3"));
    }
}
