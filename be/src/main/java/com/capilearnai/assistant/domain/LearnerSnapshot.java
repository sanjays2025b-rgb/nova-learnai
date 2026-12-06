package com.capilearnai.assistant.domain;

import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.RecommendationEngine.Recommendation;
import com.capilearnai.learning.domain.TopicAnalytics.TopicStat;

import java.math.BigDecimal;
import java.util.List;

/**
 * Everything the assistant is allowed to say about a learner, read from the database.
 * The assistant must never state performance facts that are not in this record.
 */
public record LearnerSnapshot(
        String learnerName,
        String courseTitle,
        LearnerTier tier,
        BigDecimal cumulativePercent,
        long correctAnswers,
        long answeredQuestions,
        int quizzesSubmitted,
        int baselineSubmitted,
        int baselineRequired,
        String currentModuleTitle,
        List<TopicStat> topics,
        List<Mistake> recentMistakes,
        List<Recommendation> recommendations) {

    public LearnerSnapshot {
        topics = List.copyOf(topics);
        recentMistakes = List.copyOf(recentMistakes);
        recommendations = List.copyOf(recommendations);
    }

    public boolean hasPerformanceData() {
        return answeredQuestions > 0;
    }

    /** An incorrectly answered question, with the stored explanation. */
    public record Mistake(long attemptId, long questionId, String quizTitle, String topicName, String prompt,
                          String selectedAnswer, String correctAnswer, String explanation) {
    }

    /** Course material about a topic, used to ground explanations and practice. */
    public record TopicMaterial(long topicId, String topicName, String moduleTitle,
                                List<LessonExcerpt> lessons, List<ReviewQuestion> reviewQuestions) {
        public TopicMaterial {
            lessons = List.copyOf(lessons);
            reviewQuestions = List.copyOf(reviewQuestions);
        }
    }

    public record LessonExcerpt(String title, String tier, String body) {
    }

    /** A question the learner has already answered, safe to reuse for retrieval practice. */
    public record ReviewQuestion(String prompt, List<String> options, String correctAnswer, String explanation) {
        public ReviewQuestion {
            options = List.copyOf(options);
        }
    }
}
