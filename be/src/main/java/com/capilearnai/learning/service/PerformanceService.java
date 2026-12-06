package com.capilearnai.learning.service;

import com.capilearnai.assistant.domain.LearnerSnapshot;
import com.capilearnai.assistant.domain.LearnerSnapshot.Mistake;
import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.course.AnswerOption;
import com.capilearnai.course.CourseModule;
import com.capilearnai.course.Quiz;
import com.capilearnai.learning.domain.AdaptiveClassifier;
import com.capilearnai.learning.domain.ModuleProgressPolicy.ModuleStatus;
import com.capilearnai.learning.domain.PersonalizationStatus;
import com.capilearnai.learning.domain.RecommendationEngine;
import com.capilearnai.learning.domain.RecommendationEngine.ModulePlan;
import com.capilearnai.learning.domain.RecommendationEngine.PendingQuiz;
import com.capilearnai.learning.domain.RecommendationEngine.Recommendation;
import com.capilearnai.learning.domain.TopicAnalytics;
import com.capilearnai.learning.domain.TopicAnalytics.AnswerFact;
import com.capilearnai.learning.domain.TopicAnalytics.TopicStat;
import com.capilearnai.learning.persistence.AttemptAnswer;
import com.capilearnai.learning.persistence.AttemptAnswerRepository;
import com.capilearnai.learning.persistence.QuizAttempt;
import com.capilearnai.learning.persistence.QuizAttemptRepository;
import com.capilearnai.learning.persistence.TierHistory;
import com.capilearnai.learning.persistence.TierHistoryRepository;
import com.capilearnai.learning.web.dto.LearningDtos.Analytics;
import com.capilearnai.learning.web.dto.LearningDtos.ModuleScore;
import com.capilearnai.learning.web.dto.LearningDtos.RecommendationItem;
import com.capilearnai.learning.web.dto.LearningDtos.TierChange;
import com.capilearnai.learning.web.dto.LearningDtos.TimelinePoint;
import com.capilearnai.learning.web.dto.LearningDtos.TopicPerformance;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/** Analytics, weak topics, recommendations, and the grounded learner snapshot used by the assistant. */
@Service
public class PerformanceService {

    static final int RECENT_MISTAKES = 5;

    private final LearnerStateService learnerStates;
    private final AttemptAnswerRepository attemptAnswers;
    private final TierHistoryRepository tierHistory;
    private final QuizAttemptRepository attempts;

    public PerformanceService(LearnerStateService learnerStates, AttemptAnswerRepository attemptAnswers,
                              TierHistoryRepository tierHistory, QuizAttemptRepository attempts) {
        this.learnerStates = learnerStates;
        this.attemptAnswers = attemptAnswers;
        this.tierHistory = tierHistory;
        this.attempts = attempts;
    }

    @Transactional(readOnly = true)
    public Analytics analytics(Long studentId, Long courseId) {
        return analytics(learnerStates.load(studentId, courseId));
    }

    /** Analytics for an already-loaded learner state (also used by the teacher's student view). */
    public Analytics analytics(LearnerState state) {
        List<TopicStat> stats = topicStats(state);

        List<ModuleScore> moduleScores = new ArrayList<>();
        for (CourseModule module : state.modules()) {
            long correct = 0;
            long total = 0;
            for (QuizAttempt a : state.attempts()) {
                if (a.getQuiz().getModule().getId().equals(module.getId())) {
                    correct += a.getCorrectCount();
                    total += a.getTotalCount();
                }
            }
            moduleScores.add(new ModuleScore(module.getPosition(), module.getTitle(), state.stateOf(module).status(),
                    correct, total, total == 0 ? null : AdaptiveClassifier.percent(correct, total)));
        }

        List<TimelinePoint> timeline = new ArrayList<>();
        long runningCorrect = 0;
        long runningTotal = 0;
        for (QuizAttempt a : state.attempts()) {
            runningCorrect += a.getCorrectCount();
            runningTotal += a.getTotalCount();
            timeline.add(new TimelinePoint(a.getId(), a.getQuiz().getTitle(), a.getQuiz().getKind(), a.getSubmittedAt().toString(),
                    a.getScorePercent(), AdaptiveClassifier.percent(runningCorrect, runningTotal)));
        }

        List<TierChange> changes = new ArrayList<>();
        for (TierHistory h : tierHistory.findByEnrollment(state.enrollment().getId())) {
            changes.add(new TierChange(h.getTier(), h.getCumulativePercent(), h.getCreatedAt().toString()));
        }

        return new Analytics(state.tier(), CourseLearningService.performance(state), toDtos(stats),
                toDtos(TopicAnalytics.weakTopics(stats)), moduleScores, timeline, changes);
    }

    @Transactional(readOnly = true)
    public List<TopicPerformance> weakTopics(Long studentId, Long courseId) {
        LearnerState state = learnerStates.load(studentId, courseId);
        return toDtos(TopicAnalytics.weakTopics(topicStats(state)));
    }

    @Transactional(readOnly = true)
    public List<RecommendationItem> recommendations(Long studentId, Long courseId) {
        LearnerState state = learnerStates.load(studentId, courseId);
        List<RecommendationItem> items = new ArrayList<>();
        for (Recommendation r : recommend(state, topicStats(state))) {
            items.add(new RecommendationItem(r.type().name(), r.priority().name(), r.title(), r.reason(),
                    r.targetType().name(), r.targetId(), r.modulePosition()));
        }
        return items;
    }

    /** Everything the assistant may say about this learner, read from the database. */
    @Transactional(readOnly = true)
    public LearnerSnapshot snapshot(Long studentId, Long courseId) {
        LearnerState state = learnerStates.load(studentId, courseId);
        List<AttemptAnswer> answers = attemptAnswers.findByEnrollment(state.enrollment().getId());
        List<TopicStat> stats = TopicAnalytics.summarize(facts(answers));

        List<Mistake> mistakes = new ArrayList<>();
        for (int i = answers.size() - 1; i >= 0 && mistakes.size() < RECENT_MISTAKES; i--) {
            AttemptAnswer a = answers.get(i);
            if (!a.isCorrect()) {
                mistakes.add(toMistake(a));
            }
        }

        return new LearnerSnapshot(
                state.enrollment().getStudent().getFullName(),
                state.enrollment().getCourse().getTitle(),
                state.tier(),
                state.cumulativePercent(),
                state.correctAnswers(),
                state.answeredQuestions(),
                state.quizzesSubmitted(),
                state.baselineSubmitted(),
                state.baselineRequired(),
                state.currentModule().map(CourseModule::getTitle).orElse(null),
                stats,
                mistakes,
                recommend(state, stats));
    }

    /** Incorrect answers of one of the student's own attempts. Other students' attempts return 404. */
    @Transactional(readOnly = true)
    public List<Mistake> mistakesForAttempt(Long studentId, Long attemptId) {
        attempts.findOwned(attemptId, studentId)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "Attempt not found."));
        List<Mistake> result = new ArrayList<>();
        for (AttemptAnswer a : attemptAnswers.findByAttempt(attemptId)) {
            if (!a.isCorrect()) {
                result.add(toMistake(a));
            }
        }
        return result;
    }

    // ---------------------------------------------------------------- helpers

    public List<TopicStat> topicStats(LearnerState state) {
        return TopicAnalytics.summarize(facts(attemptAnswers.findByEnrollment(state.enrollment().getId())));
    }

    static List<AnswerFact> facts(List<AttemptAnswer> answers) {
        List<AnswerFact> facts = new ArrayList<>(answers.size());
        for (AttemptAnswer a : answers) {
            var topic = a.getQuestion().getTopic();
            facts.add(new AnswerFact(topic.getId(), topic.getName(), topic.getModule().getPosition(), a.isCorrect()));
        }
        return facts;
    }

    private static Mistake toMistake(AttemptAnswer a) {
        var q = a.getQuestion();
        String correct = q.isCode() ? "Code that passes all " + q.getTests().size() + " tests"
                : q.correctOption().map(AnswerOption::getLabel).orElse("(not configured)");
        return new Mistake(a.getAttempt().getId(), q.getId(), a.getAttempt().getQuiz().getTitle(), q.getTopic().getName(),
                q.getPrompt(), a.answerText(), correct, q.getExplanation());
    }

    static List<Recommendation> recommend(LearnerState state, List<TopicStat> stats) {
        List<ModulePlan> plans = new ArrayList<>();
        for (CourseModule module : state.modules()) {
            ModuleStatus status = state.stateOf(module).status();
            List<PendingQuiz> pending = new ArrayList<>();
            if (status != ModuleStatus.LOCKED) {
                for (Quiz quiz : state.pendingQuizzes(module)) {
                    pending.add(new PendingQuiz(quiz.getId(), quiz.getTitle(), quiz.getKind()));
                }
            }
            boolean ready = state.personalizationOf(module).map(p -> p.getStatus() == PersonalizationStatus.READY).orElse(false);
            plans.add(new ModulePlan(module.getPosition(), module.getTitle(), status, pending, ready,
                    !state.materialsOf(module).isEmpty()));
        }
        return RecommendationEngine.recommend(state.tier(), stats, plans);
    }

    static List<TopicPerformance> toDtos(List<TopicStat> stats) {
        List<TopicPerformance> list = new ArrayList<>(stats.size());
        for (TopicStat s : stats) {
            list.add(new TopicPerformance(s.topicId(), s.topicName(), s.modulePosition(), s.correct(), s.total(), s.percent(), s.mastery()));
        }
        return list;
    }
}
