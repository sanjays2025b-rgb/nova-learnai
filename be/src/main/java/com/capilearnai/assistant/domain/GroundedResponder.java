package com.capilearnai.assistant.domain;

import com.capilearnai.assistant.domain.LearnerSnapshot.LessonExcerpt;
import com.capilearnai.assistant.domain.LearnerSnapshot.Mistake;
import com.capilearnai.assistant.domain.LearnerSnapshot.ReviewQuestion;
import com.capilearnai.learning.domain.RecommendationEngine.Recommendation;
import com.capilearnai.learning.domain.TopicAnalytics;
import com.capilearnai.learning.domain.TopicAnalytics.Mastery;
import com.capilearnai.learning.domain.TopicAnalytics.TopicStat;

import java.util.List;

/**
 * Deterministic answers built only from platform data and course material.
 * Used when no language model is configured or reachable, so the assistant
 * still works and never makes up performance information.
 */
public final class GroundedResponder {

    static final int MAX_REVIEW_QUESTIONS = 3;

    private GroundedResponder() {
    }

    public static String respond(AssistantContext ctx) {
        return switch (ctx.mode()) {
            case KNOWLEDGE_GAPS -> knowledgeGaps(ctx.learner());
            case STUDY_NEXT -> studyNext(ctx.learner());
            case EXPLAIN_MISTAKES -> explainMistakes(ctx.focusMistakes());
            case EXPLAIN_TOPIC -> explainTopic(ctx);
            case PRACTICE_QUESTIONS -> practice(ctx);
            case GENERAL -> general(ctx.learner());
        };
    }

    static String knowledgeGaps(LearnerSnapshot l) {
        if (!l.hasPerformanceData()) {
            return "There is no quiz data for you yet, so I can't identify knowledge gaps. "
                    + "Submit the Module 1 baseline quizzes and I'll analyse your results by topic.";
        }
        List<TopicStat> weak = TopicAnalytics.weakTopics(l.topics());
        StringBuilder sb = new StringBuilder();
        sb.append("Your cumulative score is **").append(l.cumulativePercent().toPlainString()).append("%** (")
          .append(l.correctAnswers()).append(" of ").append(l.answeredQuestions()).append(" correct).\n\n");
        if (weak.isEmpty()) {
            sb.append("No topic is currently below the 60% weak-topic threshold.\n\n");
        } else {
            sb.append("**Knowledge gaps** (weakest first):\n");
            for (TopicStat t : weak) {
                sb.append("- ").append(t.topicName()).append(": ").append(t.correct()).append('/').append(t.total())
                  .append(" correct (").append(t.percent().toPlainString()).append("%)\n");
            }
            sb.append('\n');
        }
        appendByMastery(sb, l.topics(), Mastery.DEVELOPING, "**Developing** (60-79%):");
        appendByMastery(sb, l.topics(), Mastery.STRONG, "**Strong** (80%+):");
        appendByMastery(sb, l.topics(), Mastery.INSUFFICIENT_DATA, "**Not enough answers yet to judge:**");
        return sb.toString().trim();
    }

    private static void appendByMastery(StringBuilder sb, List<TopicStat> topics, Mastery mastery, String heading) {
        List<TopicStat> matching = topics.stream().filter(t -> t.mastery() == mastery).toList();
        if (matching.isEmpty()) {
            return;
        }
        sb.append(heading).append('\n');
        for (TopicStat t : matching) {
            sb.append("- ").append(t.topicName()).append(" (").append(t.correct()).append('/').append(t.total()).append(")\n");
        }
        sb.append('\n');
    }

    static String studyNext(LearnerSnapshot l) {
        if (l.recommendations().isEmpty()) {
            return "You're all caught up: there are no pending lessons or assessments on your learning path.";
        }
        StringBuilder sb = new StringBuilder("Here is what to focus on next:\n\n");
        int i = 1;
        for (Recommendation r : l.recommendations()) {
            sb.append(i++).append(". **").append(r.title()).append("**: ").append(r.reason()).append('\n');
            if (i > 4) {
                break;
            }
        }
        return sb.toString().trim();
    }

    static String explainMistakes(List<Mistake> mistakes) {
        if (mistakes.isEmpty()) {
            return "There are no incorrect answers in that attempt. Nice work.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("You missed ").append(mistakes.size()).append(mistakes.size() == 1 ? " question" : " questions").append(".\n\n");
        int i = 1;
        for (Mistake m : mistakes) {
            sb.append("**").append(i++).append(". ").append(m.topicName()).append("**\n\n")
              .append(m.prompt()).append("\n\n")
              .append("- Your answer: ").append(m.selectedAnswer()).append('\n')
              .append("- Correct answer: ").append(m.correctAnswer()).append("\n\n")
              .append(m.explanation()).append("\n\n");
        }
        return sb.toString().trim();
    }

    static String explainTopic(AssistantContext ctx) {
        if (ctx.topic() == null || ctx.topic().lessons().isEmpty()) {
            return "I couldn't find course material for that topic.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Here is the course explanation of **").append(ctx.topic().topicName()).append("**");
        sb.append(" from ").append(ctx.topic().moduleTitle()).append(".\n\n");
        for (LessonExcerpt lesson : ctx.topic().lessons()) {
            sb.append("### ").append(lesson.title()).append("\n\n").append(lesson.body()).append("\n\n");
        }
        return sb.toString().trim();
    }

    static String practice(AssistantContext ctx) {
        if (ctx.topic() == null) {
            return "Choose a topic and I'll put together practice questions.";
        }
        List<ReviewQuestion> questions = ctx.topic().reviewQuestions();
        if (questions.isEmpty()) {
            return "Generating brand-new practice questions needs the AI model, which isn't available right now. "
                    + "Once you've answered quiz questions on **" + ctx.topic().topicName()
                    + "**, I can also replay those for retrieval practice.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Retrieval practice on **").append(ctx.topic().topicName())
          .append("**, using questions you've seen before. Try them without looking back.\n\n");
        int count = Math.min(MAX_REVIEW_QUESTIONS, questions.size());
        for (int i = 0; i < count; i++) {
            sb.append(PromptBuilder.formatReviewQuestion(i + 1, questions.get(i))).append('\n');
        }
        sb.append("**Answers**\n\n");
        for (int i = 0; i < count; i++) {
            ReviewQuestion q = questions.get(i);
            sb.append(i + 1).append(". ").append(q.correctAnswer()).append(": ").append(q.explanation()).append('\n');
        }
        return sb.toString().trim();
    }

    static String general(LearnerSnapshot l) {
        StringBuilder sb = new StringBuilder();
        sb.append("The AI model isn't available right now, so I can only answer from your course data. ");
        sb.append("Try one of the quick actions: explain a topic, practice questions, explain my mistakes, ");
        sb.append("knowledge gaps, or what to study next.");
        if (l.hasPerformanceData()) {
            sb.append("\n\nCurrent standing: **").append(l.cumulativePercent().toPlainString()).append("%** cumulative, classified as **")
              .append(l.tier()).append("**.");
        }
        return sb.toString();
    }
}
