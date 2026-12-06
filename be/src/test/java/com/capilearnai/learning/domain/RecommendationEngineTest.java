package com.capilearnai.learning.domain;

import com.capilearnai.learning.domain.ModuleProgressPolicy.ModuleStatus;
import com.capilearnai.learning.domain.RecommendationEngine.ModulePlan;
import com.capilearnai.learning.domain.RecommendationEngine.PendingQuiz;
import com.capilearnai.learning.domain.RecommendationEngine.Recommendation;
import com.capilearnai.learning.domain.RecommendationEngine.TargetType;
import com.capilearnai.learning.domain.RecommendationEngine.Type;
import com.capilearnai.learning.domain.TopicAnalytics.Mastery;
import com.capilearnai.learning.domain.TopicAnalytics.TopicStat;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RecommendationEngineTest {

    private static TopicStat stat(long id, String name, int module, int correct, int total) {
        return new TopicStat(id, name, module, correct, total, AdaptiveClassifier.percent(correct, total),
                TopicAnalytics.mastery(correct, total));
    }

    @Test
    void unclassifiedLearnerIsSentToModuleOneQuizzes() {
        ModulePlan m1 = new ModulePlan(1, "Essentials", ModuleStatus.IN_PROGRESS,
                List.of(new PendingQuiz(3, "Baseline 3", QuizKind.BASELINE), new PendingQuiz(4, "Baseline 4", QuizKind.BASELINE)),
                false, true);
        List<Recommendation> recs = RecommendationEngine.recommend(LearnerTier.UNCLASSIFIED, List.of(), List.of(m1));

        assertThat(recs).filteredOn(r -> r.type() == Type.START_BASELINE).extracting(Recommendation::targetId).containsExactly(3L, 4L);
        assertThat(recs.get(0).type()).isEqualTo(Type.START_BASELINE);
        assertThat(recs.get(0).reason()).contains("2 Module 1 quizzes remain");
        assertThat(recs).anyMatch(r -> r.type() == Type.STUDY_MODULE && r.modulePosition() == 1);
    }

    @Test
    void unclassifiedWithNoPublishedQuizzesWaitsForTeacher() {
        ModulePlan m1 = new ModulePlan(1, "Essentials", ModuleStatus.AVAILABLE, List.of(), false, true);
        List<Recommendation> recs = RecommendationEngine.recommend(LearnerTier.UNCLASSIFIED, List.of(), List.of(m1));
        assertThat(recs).extracting(Recommendation::type).containsExactly(Type.STUDY_MODULE, Type.WAIT_FOR_TEACHER);
    }

    @Test
    void weakTopicsComeFirstWithRealNumbersThenPersonalisedNotesAndQuizzes() {
        TopicStat weak = stat(10, "Dictionaries", 3, 1, 4);
        ModulePlan m3 = new ModulePlan(3, "Data Structures", ModuleStatus.IN_PROGRESS,
                List.of(new PendingQuiz(20, "Step-by-step practice", QuizKind.SPECIAL)), true, true);

        List<Recommendation> recs = RecommendationEngine.recommend(LearnerTier.SLOW, List.of(weak), List.of(m3));

        Recommendation first = recs.get(0);
        assertThat(first.type()).isEqualTo(Type.REVIEW_WEAK_TOPIC);
        assertThat(first.targetType()).isEqualTo(TargetType.MODULE);
        assertThat(first.modulePosition()).isEqualTo(3);
        assertThat(first.reason()).contains("1 of 4").contains("25%");
        assertThat(recs).anyMatch(r -> r.type() == Type.TAKE_QUIZ && r.targetId() == 20L && r.reason().contains("step-by-step"));
        assertThat(recs).anyMatch(r -> r.type() == Type.STUDY_MODULE && r.title().contains("personalised"));
    }

    @Test
    void topLearnerWithoutWeakTopicsGetsChallengeWording() {
        ModulePlan m2 = new ModulePlan(2, "Functions", ModuleStatus.AVAILABLE,
                List.of(new PendingQuiz(5, "Checkpoint", QuizKind.CHECKPOINT), new PendingQuiz(6, "Challenge", QuizKind.SPECIAL)),
                true, true);
        List<Recommendation> recs = RecommendationEngine.recommend(LearnerTier.TOP, List.of(stat(1, "Strings", 1, 5, 5)), List.of(m2));

        assertThat(recs).noneMatch(r -> r.type() == Type.REVIEW_WEAK_TOPIC);
        assertThat(recs.get(0).type()).isEqualTo(Type.TAKE_QUIZ);
        assertThat(recs).anyMatch(r -> r.targetId() != null && r.targetId() == 6L && r.reason().contains("challenge"));
    }

    @Test
    void listIsCappedAndWeakTopicsLimited() {
        List<TopicStat> weak = List.of(stat(1, "A", 2, 0, 4), stat(2, "B", 2, 0, 4), stat(3, "C", 2, 0, 4), stat(4, "D", 2, 0, 4));
        List<PendingQuiz> quizzes = List.of(new PendingQuiz(1, "Q1", QuizKind.SPECIAL), new PendingQuiz(2, "Q2", QuizKind.SPECIAL),
                new PendingQuiz(3, "Q3", QuizKind.CHECKPOINT), new PendingQuiz(4, "Q4", QuizKind.CHECKPOINT));
        ModulePlan m2 = new ModulePlan(2, "Functions", ModuleStatus.IN_PROGRESS, quizzes, true, true);
        List<Recommendation> recs = RecommendationEngine.recommend(LearnerTier.AVERAGE, weak, List.of(m2));

        assertThat(recs).hasSize(RecommendationEngine.MAX_RECOMMENDATIONS);
        assertThat(recs.stream().filter(r -> r.type() == Type.REVIEW_WEAK_TOPIC)).hasSize(RecommendationEngine.MAX_WEAK_TOPICS);
    }

    @Test
    void courseCompleteWhenEveryModuleDone() {
        List<ModulePlan> done = List.of(
                new ModulePlan(1, "M1", ModuleStatus.COMPLETED, List.of(), false, true),
                new ModulePlan(2, "M2", ModuleStatus.COMPLETED, List.of(), true, true));
        List<Recommendation> recs = RecommendationEngine.recommend(LearnerTier.TOP, List.of(), done);
        assertThat(recs).extracting(Recommendation::type).containsExactly(Type.COURSE_COMPLETE);
    }

    @Test
    void weakTopicTargetsItsModule() {
        TopicStat weak = new TopicStat(9, "Sets", 3, 0, 2, BigDecimal.ZERO.setScale(2), Mastery.WEAK);
        List<Recommendation> recs = RecommendationEngine.recommend(LearnerTier.AVERAGE, List.of(weak), List.of());
        assertThat(recs.get(0).targetType()).isEqualTo(TargetType.MODULE);
        assertThat(recs.get(0).modulePosition()).isEqualTo(3);
    }
}
