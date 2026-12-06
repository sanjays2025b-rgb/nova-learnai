package com.capilearnai.learning.domain;

import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.learning.domain.QuizGrader.GradableQuestion;
import com.capilearnai.learning.domain.QuizGrader.GradeResult;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QuizGraderTest {

    private final QuizGrader grader = new QuizGrader();

    // question 1: options 11-14, correct 12; question 2: options 21-24, correct 24
    private final List<GradableQuestion> questions = List.of(
            new GradableQuestion(1, 100, Set.of(11L, 12L, 13L, 14L), 12),
            new GradableQuestion(2, 200, Set.of(21L, 22L, 23L, 24L), 24));

    @Test
    void gradesCorrectAndIncorrectAnswers() {
        GradeResult result = grader.grade(questions, Map.of(1L, 12L, 2L, 21L));
        assertThat(result.correctCount()).isEqualTo(1);
        assertThat(result.totalCount()).isEqualTo(2);
        assertThat(result.percent()).isEqualByComparingTo("50.00");
        assertThat(result.answers()).hasSize(2);
        assertThat(result.answers().get(0).correct()).isTrue();
        assertThat(result.answers().get(1).correct()).isFalse();
        assertThat(result.answers().get(1).correctOptionId()).isEqualTo(24);
        assertThat(result.answers().get(1).topicId()).isEqualTo(200);
    }

    @Test
    void perfectScore() {
        GradeResult result = grader.grade(questions, Map.of(1L, 12L, 2L, 24L));
        assertThat(result.percent()).isEqualByComparingTo("100.00");
    }

    @Test
    void rejectsUnansweredQuestions() {
        assertThatThrownBy(() -> grader.grade(questions, Map.of(1L, 12L)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("1 question is unanswered")
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo(ErrorCodes.INVALID_SUBMISSION);
    }

    @Test
    void rejectsEmptySubmission() {
        assertThatThrownBy(() -> grader.grade(questions, Map.of())).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> grader.grade(questions, null)).isInstanceOf(ApiException.class);
    }

    @Test
    void rejectsQuestionFromAnotherQuiz() {
        assertThatThrownBy(() -> grader.grade(questions, Map.of(1L, 12L, 2L, 24L, 99L, 991L)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("does not belong");
    }

    @Test
    void rejectsOptionFromAnotherQuestion() {
        assertThatThrownBy(() -> grader.grade(questions, Map.of(1L, 21L, 2L, 24L)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("not a valid answer")
                .extracting(e -> ((ApiException) e).getStatus()).isEqualTo(400);
    }

    @Test
    void rejectsNullQuestionId() {
        Map<Long, Long> answers = new HashMap<>();
        answers.put(null, 12L);
        assertThatThrownBy(() -> grader.grade(questions, answers)).isInstanceOf(ApiException.class);
    }

    @Test
    void gradableQuestionRequiresCorrectOptionAmongOptions() {
        assertThatThrownBy(() -> new GradableQuestion(3, 1, Set.of(1L, 2L), 5))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
