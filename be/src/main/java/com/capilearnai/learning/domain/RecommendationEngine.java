package com.capilearnai.learning.domain;

import com.capilearnai.learning.domain.ModuleProgressPolicy.ModuleStatus;
import com.capilearnai.learning.domain.TopicAnalytics.TopicStat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Produces a short, prioritised list of next steps from a learner's real data.
 * Deterministic and explainable: every recommendation carries the reason it was made.
 */
public final class RecommendationEngine {

    public static final int MAX_RECOMMENDATIONS = 6;
    public static final int MAX_WEAK_TOPICS = 3;

    public enum Type { START_BASELINE, REVIEW_WEAK_TOPIC, TAKE_QUIZ, STUDY_MODULE, WAIT_FOR_TEACHER, COURSE_COMPLETE }

    public enum Priority { HIGH, MEDIUM, LOW }

    public enum TargetType { QUIZ, MODULE, NONE }

    public record PendingQuiz(long quizId, String title, QuizKind kind) {
    }

    /**
     * @param personalizedReady whether AI-adapted notes are ready for this learner (modules 2-5)
     * @param hasMaterial       whether the teacher has added any material to the module
     */
    public record ModulePlan(int position, String title, ModuleStatus status, List<PendingQuiz> pendingQuizzes,
                             boolean personalizedReady, boolean hasMaterial) {
    }

    public record Recommendation(Type type, Priority priority, String title, String reason,
                                 TargetType targetType, Long targetId, Integer modulePosition) {
    }

    private RecommendationEngine() {
    }

    public static List<Recommendation> recommend(LearnerTier tier, List<TopicStat> topicStats, List<ModulePlan> modules) {
        Map<String, Recommendation> out = new LinkedHashMap<>();
        Optional<ModulePlan> first = modules.stream().filter(m -> m.position() == 1).findFirst();

        if (tier == LearnerTier.UNCLASSIFIED) {
            first.ifPresent(m -> {
                int remaining = m.pendingQuizzes().size();
                if (m.hasMaterial()) {
                    add(out, new Recommendation(Type.STUDY_MODULE, remaining == 0 ? Priority.HIGH : Priority.MEDIUM,
                            "Study Module 1: " + m.title(), "Module 1 material prepares you for the baseline quizzes.",
                            TargetType.MODULE, null, 1));
                }
                for (PendingQuiz quiz : m.pendingQuizzes()) {
                    add(out, new Recommendation(Type.START_BASELINE, Priority.HIGH, "Take " + quiz.title(),
                            remaining + " Module 1 " + (remaining == 1 ? "quiz remains" : "quizzes remain")
                                    + " before your personalised learning path unlocks.",
                            TargetType.QUIZ, quiz.quizId(), 1));
                }
                if (remaining == 0) {
                    add(out, new Recommendation(Type.WAIT_FOR_TEACHER, Priority.LOW, "Module 1 quizzes are on the way",
                            "Your teacher hasn't published the Module 1 quizzes yet. Your path is set once you complete them.",
                            TargetType.NONE, null, 1));
                }
            });
            return limit(out);
        }

        // 1. Weak topics, weakest first.
        List<TopicStat> weak = TopicAnalytics.weakTopics(topicStats);
        for (TopicStat topic : weak.subList(0, Math.min(MAX_WEAK_TOPICS, weak.size()))) {
            add(out, new Recommendation(Type.REVIEW_WEAK_TOPIC, Priority.HIGH, "Review " + topic.topicName(),
                    "You answered " + topic.correct() + " of " + topic.total() + " questions correctly ("
                            + topic.percent().stripTrailingZeros().toPlainString() + "%) on this topic.",
                    TargetType.MODULE, null, topic.modulePosition()));
        }

        // 2. Current module: notes, then its assessments.
        Optional<ModulePlan> current = modules.stream()
                .filter(m -> m.status() == ModuleStatus.AVAILABLE || m.status() == ModuleStatus.IN_PROGRESS)
                .min((a, b) -> Integer.compare(a.position(), b.position()));
        current.ifPresent(m -> {
            if (m.position() > 1 && m.personalizedReady()) {
                add(out, new Recommendation(Type.STUDY_MODULE, Priority.MEDIUM, "Read your personalised notes: " + m.title(),
                        "Module " + m.position() + " has been adapted to your level and weak topics.",
                        TargetType.MODULE, null, m.position()));
            } else if (m.hasMaterial() || m.position() > 1) {
                add(out, new Recommendation(Type.STUDY_MODULE, Priority.MEDIUM, "Open Module " + m.position() + ": " + m.title(),
                        m.position() > 1 ? "Your personalised version of this module is prepared when you open it."
                                : "Study the module material before its quizzes.",
                        TargetType.MODULE, null, m.position()));
            }
            for (PendingQuiz quiz : m.pendingQuizzes()) {
                add(out, new Recommendation(Type.TAKE_QUIZ, Priority.HIGH, "Take " + quiz.title(),
                        quizReason(quiz.kind(), tier, m.position()), TargetType.QUIZ, quiz.quizId(), m.position()));
            }
            if (m.pendingQuizzes().isEmpty() && m.status() == ModuleStatus.AVAILABLE && m.position() > 1 && !m.personalizedReady()) {
                add(out, new Recommendation(Type.WAIT_FOR_TEACHER, Priority.LOW, "Assessments for Module " + m.position() + " are being prepared",
                        "Your special quiz is created with your personalised notes, and checkpoint quizzes come from your teacher.",
                        TargetType.MODULE, null, m.position()));
            }
        });

        // 3. Pending work in earlier modules (e.g. quizzes added after a tier change or by the teacher).
        for (ModulePlan m : modules) {
            if (current.isPresent() && m.position() == current.get().position()) {
                continue;
            }
            if (m.status() == ModuleStatus.IN_PROGRESS) {
                for (PendingQuiz quiz : m.pendingQuizzes()) {
                    add(out, new Recommendation(Type.TAKE_QUIZ, Priority.MEDIUM, "Catch up: " + quiz.title(),
                            "This assessment was added to Module " + m.position() + " after you started it.",
                            TargetType.QUIZ, quiz.quizId(), m.position()));
                }
            }
        }

        boolean allComplete = !modules.isEmpty() && modules.stream().allMatch(m -> m.status() == ModuleStatus.COMPLETED);
        if (allComplete) {
            add(out, new Recommendation(Type.COURSE_COMPLETE, weak.isEmpty() ? Priority.MEDIUM : Priority.LOW, "Course complete",
                    weak.isEmpty() ? "You have completed every assigned assessment with no weak topics remaining."
                            : "You have completed every assigned assessment. Revisit the weak topics above to consolidate.",
                    TargetType.NONE, null, null));
        }
        return limit(out);
    }

    private static String quizReason(QuizKind kind, LearnerTier tier, int position) {
        return switch (kind) {
            case BASELINE -> "Module 1 quizzes determine your learning path.";
            case CHECKPOINT -> "Your teacher's checkpoint for Module " + position + ".";
            case SPECIAL -> switch (tier) {
                case TOP -> "A challenge quiz prepared for you to stretch further.";
                case AVERAGE -> "A practice quiz targeting the topics you are still building.";
                case SLOW, UNCLASSIFIED -> "A step-by-step quiz to rebuild the fundamentals of Module " + position + ".";
            };
        };
    }

    private static void add(Map<String, Recommendation> out, Recommendation r) {
        String key = r.type() + ":" + r.targetType() + ":" + (r.targetId() != null ? r.targetId() : r.modulePosition() + ":" + r.title());
        out.putIfAbsent(key, r);
    }

    private static List<Recommendation> limit(Map<String, Recommendation> out) {
        List<Recommendation> list = new ArrayList<>(out.values());
        // High priority first, keeping insertion order within a priority.
        list.sort((a, b) -> Integer.compare(a.priority().ordinal(), b.priority().ordinal()));
        return List.copyOf(list.subList(0, Math.min(MAX_RECOMMENDATIONS, list.size())));
    }
}
