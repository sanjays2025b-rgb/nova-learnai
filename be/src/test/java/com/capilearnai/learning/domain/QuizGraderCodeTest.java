package com.capilearnai.learning.domain;

import com.capilearnai.common.error.ApiException;
import com.capilearnai.learning.domain.QuizGrader.GradableQuestion;
import com.capilearnai.learning.domain.QuizGrader.GradeResult;
import com.capilearnai.learning.domain.QuizGrader.Response;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuizGraderCodeTest {

    private final QuizGrader grader = new QuizGrader();
    private final List<GradableQuestion> mixed = List.of(
            new GradableQuestion(1, 100, Set.of(11L, 12L), 12),
            GradableQuestion.code(2, 200, 3));

    private Map<Long, Response> answers(Response one, Response two) {
        Map<Long, Response> m = new LinkedHashMap<>();
        m.put(1L, one);
        m.put(2L, two);
        return m;
    }

    @Test
    void codeIsCorrectOnlyWhenEveryTestPasses() {
        GradeResult all = grader.gradeResponses(mixed, answers(Response.option(12), Response.code("def f(): pass", 3, 3)));
        assertThat(all.correctCount()).isEqualTo(2);
        assertThat(all.answers().get(1).code()).isEqualTo("def f(): pass");
        assertThat(all.answers().get(1).selectedOptionId()).isNull();

        GradeResult some = grader.gradeResponses(mixed, answers(Response.option(12), Response.code("x", 2, 3)));
        assertThat(some.correctCount()).isEqualTo(1);
        assertThat(some.answers().get(1).correct()).isFalse();
        assertThat(some.answers().get(1).testsPassed()).isEqualTo(2);
        assertThat(some.percent()).isEqualByComparingTo("50.00");
    }

    @Test
    void testCountsMustMatchTheQuestion() {
        assertThatThrownBy(() -> grader.gradeResponses(mixed, answers(Response.option(12), Response.code("x", 2, 2))))
                .isInstanceOf(ApiException.class).hasMessageContaining("Run the tests");
        assertThatThrownBy(() -> grader.gradeResponses(mixed, answers(Response.option(12), Response.code("x", 4, 3))))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> grader.gradeResponses(mixed, answers(Response.option(12), new Response(null, "x", null, 3))))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void answerTypeMustMatchTheQuestion() {
        assertThatThrownBy(() -> grader.gradeResponses(mixed, answers(Response.code("x", 1, 1), Response.code("x", 3, 3))))
                .isInstanceOf(ApiException.class).hasMessageContaining("needs one chosen option");
        assertThatThrownBy(() -> grader.gradeResponses(mixed, answers(Response.option(12), Response.option(11))))
                .isInstanceOf(ApiException.class).hasMessageContaining("needs your Python code");
    }

    @Test
    void codeLengthIsLimited() {
        String huge = "x".repeat(QuizGrader.MAX_CODE_LENGTH + 1);
        assertThatThrownBy(() -> grader.gradeResponses(mixed, answers(Response.option(12), Response.code(huge, 3, 3))))
                .isInstanceOf(ApiException.class).hasMessageContaining("too long");
    }

    @Test
    void aCodingQuestionNeedsTests() {
        assertThatThrownBy(() -> GradableQuestion.code(5, 1, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
