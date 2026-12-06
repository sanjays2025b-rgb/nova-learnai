package com.capilearnai.teacher;

import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.QuizKind;
import com.capilearnai.learning.domain.TopicAnalytics.Mastery;
import com.capilearnai.teacher.GradebookCalculator.AnswerFactRow;
import com.capilearnai.teacher.GradebookCalculator.AttemptFact;
import com.capilearnai.teacher.GradebookCalculator.QuizFact;
import com.capilearnai.teacher.GradebookCalculator.Result;
import com.capilearnai.teacher.GradebookCalculator.StudentFact;
import com.capilearnai.teacher.TeacherDtos.ClassTopic;
import com.capilearnai.teacher.TeacherDtos.GradebookRow;
import com.capilearnai.teacher.TeacherDtos.QuizStat;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GradebookCalculatorTest {

    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

    private static StudentFact student(long enrollmentId, String name, LearnerTier tier) {
        return new StudentFact(enrollmentId, 100 + enrollmentId, name, name.toLowerCase(), tier, 1, T0);
    }

    private static AttemptFact attempt(long enrollmentId, long quizId, int correct, int total, int minutes) {
        return new AttemptFact(enrollmentId, quizId, correct, total,
                new BigDecimal(correct * 100).divide(new BigDecimal(total), 2, java.math.RoundingMode.HALF_UP),
                T0.plusSeconds(60L * minutes));
    }

    private static List<AnswerFactRow> answers(long enrollmentId, long quizId, long firstQuestionId, long topicId, String topic,
                                               boolean... correct) {
        List<AnswerFactRow> rows = new ArrayList<>();
        for (int i = 0; i < correct.length; i++) {
            rows.add(new AnswerFactRow(enrollmentId, quizId, firstQuestionId + i, "Question " + (firstQuestionId + i), topicId,
                    topic, 1, correct[i]));
        }
        return rows;
    }

    private static final List<QuizFact> QUIZZES = List.of(
            new QuizFact(1, "Baseline A", 1, "Intro", QuizKind.BASELINE, true, null, 4),
            new QuizFact(2, "Draft", 1, "Intro", QuizKind.BASELINE, false, null, 3),
            new QuizFact(3, "Checkpoint", 2, "Loops", QuizKind.CHECKPOINT, true, null, 2),
            new QuizFact(9, "Special for Ann", 2, "Loops", QuizKind.SPECIAL, true, 1L, 5),
            new QuizFact(10, "Special 2 for Ann", 2, "Loops", QuizKind.SPECIAL, true, 1L, 5));

    @Test
    void buildsColumnsCellsCumulativeAndRanks() {
        List<StudentFact> students = List.of(student(1, "Ann", LearnerTier.TOP), student(2, "Ben", LearnerTier.AVERAGE),
                student(3, "Cal", LearnerTier.UNCLASSIFIED), student(4, "Dee", LearnerTier.TOP));
        List<AttemptFact> attempts = List.of(
                attempt(1, 1, 4, 4, 1), attempt(1, 3, 1, 2, 5), attempt(1, 9, 5, 5, 9),
                attempt(2, 1, 2, 4, 2),
                attempt(4, 1, 4, 4, 3), attempt(4, 3, 2, 2, 4), attempt(4, 99, 1, 1, 4)); // 99: unknown quiz is ignored

        Result r = GradebookCalculator.build(students, QUIZZES, attempts, List.of());

        // Unpublished quiz without submissions is not a column; special quizzes are never columns.
        assertThat(r.columns()).extracting(TeacherDtos.GradebookColumn::quizId).containsExactly(1L, 3L);

        GradebookRow ann = r.students().get(0);
        assertThat(ann.grades()).containsOnlyKeys("1", "3");
        assertThat(ann.grades().get("3").correct()).isEqualTo(1);
        assertThat(ann.cumulativePercent()).isEqualByComparingTo("90.91"); // 10/11, special included
        assertThat(ann.specialSubmitted()).isEqualTo(1);
        assertThat(ann.specialAssigned()).isEqualTo(2);
        assertThat(ann.specialPercent()).isEqualByComparingTo("100.00");
        assertThat(ann.modules().get(0).percent()).isEqualByComparingTo("100.00");
        assertThat(ann.modules().get(1).correct()).isEqualTo(6);
        assertThat(ann.modules().get(1).total()).isEqualTo(7);
        assertThat(ann.modules().get(2).percent()).isNull();
        assertThat(ann.lastActivityAt()).isEqualTo(T0.plusSeconds(540).toString());

        GradebookRow cal = r.students().get(2);
        assertThat(cal.cumulativePercent()).isNull();
        assertThat(cal.rank()).isNull();
        assertThat(cal.grades()).isEmpty();

        // Dee 6/6 = 100 -> rank 1; Ann 90.91 -> 2; Ben 50 -> 3.
        assertThat(r.students()).extracting(GradebookRow::rank).containsExactly(2, 3, null, 1);
        assertThat(r.averagePercent()).isEqualByComparingTo("85.71"); // 18/21 pooled over every answer
        assertThat(r.medianPercent()).isEqualByComparingTo("90.91");
        assertThat(r.quizzesSubmitted()).isEqualTo(6);
        assertThat(r.histogram()).containsExactly(0, 0, 0, 0, 0, 1, 0, 0, 0, 2);
    }

    @Test
    void tiesShareARank() {
        List<StudentFact> students = List.of(student(1, "Ann", LearnerTier.TOP), student(2, "Ben", LearnerTier.TOP),
                student(3, "Cal", LearnerTier.SLOW));
        Result r = GradebookCalculator.build(students, QUIZZES,
                List.of(attempt(1, 1, 3, 4, 1), attempt(2, 1, 3, 4, 2), attempt(3, 1, 1, 4, 3)), List.of());
        assertThat(r.students()).extracting(GradebookRow::rank).containsExactly(1, 1, 3);
    }

    @Test
    void quizStatisticsAndHardestQuestions() {
        List<StudentFact> students = List.of(student(1, "Ann", LearnerTier.TOP), student(2, "Ben", LearnerTier.AVERAGE),
                student(3, "Cal", LearnerTier.SLOW));
        List<AnswerFactRow> answers = new ArrayList<>();
        answers.addAll(answers(1, 1, 11, 7, "Variables", true, true, true, false));
        answers.addAll(answers(2, 1, 11, 7, "Variables", true, false, true, false));

        Result r = GradebookCalculator.build(students, QUIZZES, List.of(attempt(1, 1, 3, 4, 1), attempt(2, 1, 2, 4, 2)), answers);

        QuizStat baseline = r.quizzes().get(0);
        assertThat(baseline.submissions()).isEqualTo(2);
        assertThat(baseline.notSubmitted()).isEqualTo(1);
        assertThat(baseline.averagePercent()).isEqualByComparingTo("62.50");
        assertThat(baseline.lowestPercent()).isEqualByComparingTo("50.00");
        assertThat(baseline.highestPercent()).isEqualByComparingTo("75.00");
        // Q14 0/2 first, then Q12 1/2. Questions everyone got right are not listed.
        assertThat(baseline.hardestQuestions()).extracting(TeacherDtos.QuestionStat::questionId).containsExactly(14L, 12L);
        assertThat(baseline.hardestQuestions().get(0).correctPercent()).isEqualByComparingTo("0.00");

        QuizStat checkpoint = r.quizzes().get(1);
        assertThat(checkpoint.submissions()).isZero();
        assertThat(checkpoint.averagePercent()).isNull();
        assertThat(checkpoint.hardestQuestions()).isEmpty();

        ClassTopic variables = r.topics().get(0);
        assertThat(variables.correct()).isEqualTo(5);
        assertThat(variables.total()).isEqualTo(8);
        assertThat(variables.mastery()).isEqualTo(Mastery.DEVELOPING);
        assertThat(variables.studentsWeak()).isEqualTo(1); // Ben 2/4 = 50% is weak; Ann 75% is not
        assertThat(r.students().get(1).weakTopics()).containsExactly("Variables");
    }

    @Test
    void emptyCourse() {
        Result r = GradebookCalculator.build(List.of(), List.of(), List.of(), List.of());
        assertThat(r.students()).isEmpty();
        assertThat(r.averagePercent()).isNull();
        assertThat(r.medianPercent()).isNull();
        assertThat(r.histogram()).hasSize(10).containsOnly(0);
    }

    @Test
    void medianOfEvenCountAveragesTheMiddlePair() {
        assertThat(GradebookCalculator.median(List.of(new BigDecimal("40"), new BigDecimal("90"), new BigDecimal("60"),
                new BigDecimal("80")))).isEqualByComparingTo("70.00");
    }
}
