package com.capilearnai.teacher;

import com.capilearnai.learning.domain.AdaptiveClassifier;
import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.QuizKind;
import com.capilearnai.learning.domain.TopicAnalytics;
import com.capilearnai.learning.domain.TopicAnalytics.AnswerFact;
import com.capilearnai.learning.domain.TopicAnalytics.TopicStat;
import com.capilearnai.teacher.TeacherDtos.ClassTopic;
import com.capilearnai.teacher.TeacherDtos.GradeCell;
import com.capilearnai.teacher.TeacherDtos.GradebookColumn;
import com.capilearnai.teacher.TeacherDtos.GradebookRow;
import com.capilearnai.teacher.TeacherDtos.ModuleMark;
import com.capilearnai.teacher.TeacherDtos.QuestionStat;
import com.capilearnai.teacher.TeacherDtos.QuizStat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Builds a course gradebook from plain facts (no database access), so the arithmetic can be unit-tested.
 * <ul>
 *   <li>Columns are the teacher's quizzes (Module 1 baseline and Modules 2-5 checkpoints) that are published or
 *   already have submissions. AI special quizzes differ per student, so they are summarised per student instead.</li>
 *   <li>Cumulative marks count every submitted answer, special quizzes included, exactly like the student's own view.</li>
 *   <li>Ranks use standard competition ranking (1, 1, 3) and only include students who have answered something.</li>
 * </ul>
 */
public final class GradebookCalculator {

    /** How many of the most-missed questions to show per quiz. */
    static final int HARDEST_QUESTIONS = 3;
    static final int MODULES = 5;

    public record StudentFact(long enrollmentId, long studentId, String fullName, String username, LearnerTier tier,
                              int modulesCompleted, Instant enrolledAt) {
    }

    public record QuizFact(long quizId, String title, int modulePosition, String moduleTitle, QuizKind kind,
                           boolean published, Long ownerEnrollmentId, int questionCount) {
    }

    public record AttemptFact(long enrollmentId, long quizId, int correct, int total, BigDecimal percent, Instant submittedAt) {
    }

    public record AnswerFactRow(long enrollmentId, long quizId, long questionId, String prompt, long topicId,
                                String topicName, int modulePosition, boolean correct) {
    }

    public record Result(List<GradebookColumn> columns, List<GradebookRow> students, List<QuizStat> quizzes,
                         List<ClassTopic> topics, List<Integer> histogram, BigDecimal averagePercent,
                         BigDecimal medianPercent, long quizzesSubmitted) {
    }

    private GradebookCalculator() {
    }

    public static Result build(List<StudentFact> students, List<QuizFact> quizzes, List<AttemptFact> attempts,
                               List<AnswerFactRow> answers) {
        Map<Long, QuizFact> quizById = new HashMap<>();
        for (QuizFact q : quizzes) {
            quizById.put(q.quizId(), q);
        }
        Map<Long, List<AttemptFact>> attemptsByEnrollment = new HashMap<>();
        Map<Long, List<AttemptFact>> attemptsByQuiz = new HashMap<>();
        for (AttemptFact a : attempts) {
            if (!quizById.containsKey(a.quizId())) {
                continue;
            }
            attemptsByEnrollment.computeIfAbsent(a.enrollmentId(), k -> new ArrayList<>()).add(a);
            attemptsByQuiz.computeIfAbsent(a.quizId(), k -> new ArrayList<>()).add(a);
        }
        Map<Long, List<AnswerFactRow>> answersByEnrollment = new HashMap<>();
        for (AnswerFactRow a : answers) {
            answersByEnrollment.computeIfAbsent(a.enrollmentId(), k -> new ArrayList<>()).add(a);
        }

        // ---- columns: teacher quizzes, in module and position order (input order is kept)
        List<GradebookColumn> columns = new ArrayList<>();
        for (QuizFact q : quizzes) {
            if (q.kind() == QuizKind.SPECIAL) {
                continue;
            }
            if (q.published() || attemptsByQuiz.containsKey(q.quizId())) {
                columns.add(new GradebookColumn(q.quizId(), q.title(), q.modulePosition(), q.moduleTitle(), q.kind(),
                        q.questionCount(), q.published()));
            }
        }

        // ---- one row per student
        List<GradebookRow> rows = new ArrayList<>();
        List<BigDecimal> scored = new ArrayList<>();
        long correctSum = 0;
        long answeredSum = 0;
        long submittedSum = 0;
        for (StudentFact s : students) {
            List<AttemptFact> mine = attemptsByEnrollment.getOrDefault(s.enrollmentId(), List.of());
            Map<String, GradeCell> grades = new LinkedHashMap<>();
            long correct = 0;
            long answered = 0;
            int specialSubmitted = 0;
            long specialCorrect = 0;
            long specialTotal = 0;
            long[][] perModule = new long[MODULES + 1][2];
            Instant last = null;
            for (AttemptFact a : mine) {
                QuizFact q = quizById.get(a.quizId());
                correct += a.correct();
                answered += a.total();
                if (q.modulePosition() >= 1 && q.modulePosition() <= MODULES) {
                    perModule[q.modulePosition()][0] += a.correct();
                    perModule[q.modulePosition()][1] += a.total();
                }
                if (q.kind() == QuizKind.SPECIAL) {
                    specialSubmitted++;
                    specialCorrect += a.correct();
                    specialTotal += a.total();
                } else {
                    grades.put(String.valueOf(a.quizId()),
                            new GradeCell(a.percent(), a.correct(), a.total(), a.submittedAt().toString()));
                }
                if (last == null || a.submittedAt().isAfter(last)) {
                    last = a.submittedAt();
                }
            }
            int specialAssigned = 0;
            for (QuizFact q : quizzes) {
                if (q.kind() == QuizKind.SPECIAL && Objects.equals(q.ownerEnrollmentId(), s.enrollmentId())) {
                    specialAssigned++;
                }
            }
            List<ModuleMark> modules = new ArrayList<>();
            for (int p = 1; p <= MODULES; p++) {
                long c = perModule[p][0];
                long t = perModule[p][1];
                modules.add(new ModuleMark(p, t == 0 ? null : AdaptiveClassifier.percent(c, t), c, t));
            }
            List<String> weak = TopicAnalytics.weakTopics(TopicAnalytics.summarize(facts(
                    answersByEnrollment.getOrDefault(s.enrollmentId(), List.of())))).stream().map(TopicStat::topicName).toList();
            BigDecimal cumulative = answered == 0 ? null : AdaptiveClassifier.percent(correct, answered);
            if (cumulative != null) {
                scored.add(cumulative);
            }
            correctSum += correct;
            answeredSum += answered;
            submittedSum += mine.size();
            rows.add(new GradebookRow(s.studentId(), s.fullName(), s.username(), s.tier(), cumulative, correct, answered,
                    null, grades, modules, specialSubmitted, specialAssigned,
                    specialTotal == 0 ? null : AdaptiveClassifier.percent(specialCorrect, specialTotal),
                    mine.size(), s.modulesCompleted(), weak,
                    last == null ? null : last.toString(), s.enrolledAt() == null ? null : s.enrolledAt().toString()));
        }
        rows = withRanks(rows);

        // ---- per-quiz statistics for the teacher's quizzes
        Map<Long, List<AnswerFactRow>> answersByQuiz = new HashMap<>();
        for (AnswerFactRow a : answers) {
            answersByQuiz.computeIfAbsent(a.quizId(), k -> new ArrayList<>()).add(a);
        }
        List<QuizStat> quizStats = new ArrayList<>();
        for (GradebookColumn c : columns) {
            List<AttemptFact> list = attemptsByQuiz.getOrDefault(c.quizId(), List.of());
            BigDecimal min = null;
            BigDecimal max = null;
            long qc = 0;
            long qt = 0;
            for (AttemptFact a : list) {
                min = min == null || a.percent().compareTo(min) < 0 ? a.percent() : min;
                max = max == null || a.percent().compareTo(max) > 0 ? a.percent() : max;
                qc += a.correct();
                qt += a.total();
            }
            quizStats.add(new QuizStat(c.quizId(), c.title(), c.modulePosition(), list.size(),
                    Math.max(0, students.size() - list.size()), qt == 0 ? null : AdaptiveClassifier.percent(qc, qt),
                    min, max, hardest(answersByQuiz.getOrDefault(c.quizId(), List.of()))));
        }

        // ---- class-wide topic accuracy
        List<AnswerFact> allFacts = facts(answers);
        Map<Long, Integer> weakCounts = new HashMap<>();
        for (StudentFact s : students) {
            for (TopicStat t : TopicAnalytics.weakTopics(TopicAnalytics.summarize(facts(
                    answersByEnrollment.getOrDefault(s.enrollmentId(), List.of()))))) {
                weakCounts.merge(t.topicId(), 1, Integer::sum);
            }
        }
        List<ClassTopic> topics = new ArrayList<>();
        for (TopicStat t : TopicAnalytics.summarize(allFacts)) {
            topics.add(new ClassTopic(t.topicId(), t.topicName(), t.modulePosition(), t.correct(), t.total(), t.percent(),
                    t.mastery(), weakCounts.getOrDefault(t.topicId(), 0)));
        }

        return new Result(columns, rows, quizStats, topics, histogram(scored),
                answeredSum == 0 ? null : AdaptiveClassifier.percent(correctSum, answeredSum), median(scored), submittedSum);
    }

    /** Ten bands of cumulative percent: 0-9, 10-19, ... 90-100 (100 falls in the last band). */
    static List<Integer> histogram(List<BigDecimal> scores) {
        int[] bands = new int[10];
        for (BigDecimal s : scores) {
            int band = Math.min(9, s.intValue() / 10);
            bands[Math.max(0, band)]++;
        }
        List<Integer> out = new ArrayList<>(10);
        for (int b : bands) {
            out.add(b);
        }
        return out;
    }

    static BigDecimal median(List<BigDecimal> scores) {
        if (scores.isEmpty()) {
            return null;
        }
        List<BigDecimal> sorted = new ArrayList<>(scores);
        sorted.sort(Comparator.naturalOrder());
        int n = sorted.size();
        if (n % 2 == 1) {
            return sorted.get(n / 2);
        }
        return sorted.get(n / 2 - 1).add(sorted.get(n / 2)).divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
    }

    /** Competition ranking by cumulative percent; students with nothing answered get no rank. */
    static List<GradebookRow> withRanks(List<GradebookRow> rows) {
        List<BigDecimal> ordered = rows.stream().map(GradebookRow::cumulativePercent).filter(Objects::nonNull)
                .sorted(Comparator.reverseOrder()).toList();
        List<GradebookRow> out = new ArrayList<>(rows.size());
        for (GradebookRow r : rows) {
            Integer rank = null;
            if (r.cumulativePercent() != null) {
                int better = 0;
                for (BigDecimal other : ordered) {
                    if (other.compareTo(r.cumulativePercent()) > 0) {
                        better++;
                    }
                }
                rank = better + 1;
            }
            out.add(new GradebookRow(r.studentId(), r.fullName(), r.username(), r.tier(), r.cumulativePercent(),
                    r.correctAnswers(), r.answeredQuestions(), rank, r.grades(), r.modules(), r.specialSubmitted(),
                    r.specialAssigned(), r.specialPercent(), r.quizzesSubmitted(), r.modulesCompleted(), r.weakTopics(),
                    r.lastActivityAt(), r.enrolledAt()));
        }
        return out;
    }

    /** Questions most students got wrong (at least 2 answers), lowest success rate first. */
    static List<QuestionStat> hardest(List<AnswerFactRow> answers) {
        Map<Long, long[]> counts = new TreeMap<>();
        Map<Long, AnswerFactRow> meta = new HashMap<>();
        for (AnswerFactRow a : answers) {
            long[] c = counts.computeIfAbsent(a.questionId(), k -> new long[2]);
            c[1]++;
            if (a.correct()) {
                c[0]++;
            }
            meta.putIfAbsent(a.questionId(), a);
        }
        List<QuestionStat> stats = new ArrayList<>();
        for (Map.Entry<Long, long[]> e : counts.entrySet()) {
            long[] c = e.getValue();
            if (c[1] < 2 || c[0] == c[1]) {
                continue;
            }
            AnswerFactRow m = meta.get(e.getKey());
            stats.add(new QuestionStat(e.getKey(), m.prompt(), m.topicName(), (int) c[1], (int) c[0],
                    AdaptiveClassifier.percent(c[0], c[1])));
        }
        stats.sort(Comparator.comparing(QuestionStat::correctPercent).thenComparing(QuestionStat::answered, Comparator.reverseOrder()));
        return stats.size() > HARDEST_QUESTIONS ? List.copyOf(stats.subList(0, HARDEST_QUESTIONS)) : stats;
    }

    private static List<AnswerFact> facts(List<AnswerFactRow> rows) {
        List<AnswerFact> facts = new ArrayList<>(rows.size());
        for (AnswerFactRow r : rows) {
            facts.add(new AnswerFact(r.topicId(), r.topicName(), r.modulePosition(), r.correct()));
        }
        return facts;
    }
}
