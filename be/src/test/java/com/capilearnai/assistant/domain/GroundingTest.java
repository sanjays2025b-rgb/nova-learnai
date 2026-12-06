package com.capilearnai.assistant.domain;

import com.capilearnai.assistant.domain.LearnerSnapshot.LessonExcerpt;
import com.capilearnai.assistant.domain.LearnerSnapshot.Mistake;
import com.capilearnai.assistant.domain.LearnerSnapshot.ReviewQuestion;
import com.capilearnai.assistant.domain.LearnerSnapshot.TopicMaterial;
import com.capilearnai.learning.domain.AdaptiveClassifier;
import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.TopicAnalytics;
import com.capilearnai.learning.domain.TopicAnalytics.TopicStat;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The assistant must only state performance facts that exist in the learner's data. */
class GroundingTest {

    private static TopicStat stat(long id, String name, int correct, int total) {
        return new TopicStat(id, name, 2, correct, total, AdaptiveClassifier.percent(correct, total), TopicAnalytics.mastery(correct, total));
    }

    private static LearnerSnapshot emptyLearner() {
        return new LearnerSnapshot("Asha", "Python Programming Foundations", LearnerTier.UNCLASSIFIED,
                new BigDecimal("0.00"), 0, 0, 0, 0, 4, "Python Essentials (Baseline)", List.of(), List.of(), List.of());
    }

    private static LearnerSnapshot learnerWithData() {
        return new LearnerSnapshot("Asha", "Python Programming Foundations", LearnerTier.AVERAGE,
                new BigDecimal("62.50"), 15, 24, 5, 4, 4, "Functions & Scope",
                List.of(stat(1, "Strings", 5, 5), stat(2, "Scope & Return Values", 1, 4), stat(3, "Operators", 3, 5)),
                List.of(new Mistake(7, 70, "Module 2 Checkpoint", "Scope & Return Values", "What does this print?", "2", "1",
                        "The assignment creates a local variable.")),
                List.of());
    }

    @Test
    void knowledgeGapsWithoutDataSaysSoAndInventsNothing() {
        String answer = GroundedResponder.respond(new AssistantContext(AssistantMode.KNOWLEDGE_GAPS, "", emptyLearner(), null, null));
        assertThat(answer).contains("no quiz data");
        assertThat(answer).doesNotContain("%");
    }

    @Test
    void knowledgeGapsUseExactStoredNumbers() {
        String answer = GroundedResponder.respond(new AssistantContext(AssistantMode.KNOWLEDGE_GAPS, "", learnerWithData(), null, null));
        assertThat(answer).contains("62.50%").contains("15 of 24");
        assertThat(answer).contains("Scope & Return Values: 1/4 correct (25.00%)");
        assertThat(answer).contains("Strings (5/5)");
        assertThat(answer).contains("Operators (3/5)");
    }

    @Test
    void explainMistakesUsesStoredExplanations() {
        LearnerSnapshot l = learnerWithData();
        String answer = GroundedResponder.respond(new AssistantContext(AssistantMode.EXPLAIN_MISTAKES, "", l, null, l.recentMistakes()));
        assertThat(answer).contains("You missed 1 question").contains("Correct answer: 1").contains("creates a local variable");
    }

    @Test
    void practiceWithoutSeenQuestionsIsHonestAboutLimitations() {
        TopicMaterial topic = new TopicMaterial(4, "Sets", "Core Data Structures", List.of(), List.of());
        String answer = GroundedResponder.respond(new AssistantContext(AssistantMode.PRACTICE_QUESTIONS, "", emptyLearner(), topic, null));
        assertThat(answer).contains("needs the AI model");
    }

    @Test
    void practiceReplaysSeenQuestionsWithAnswersAtTheEnd() {
        TopicMaterial topic = new TopicMaterial(4, "Sets", "Core Data Structures", List.of(),
                List.of(new ReviewQuestion("What is len({1, 2, 2})?", List.of("2", "3", "1", "Error"), "2", "Duplicates are dropped.")));
        String answer = GroundedResponder.respond(new AssistantContext(AssistantMode.PRACTICE_QUESTIONS, "", emptyLearner(), topic, null));
        assertThat(answer.indexOf("What is len")).isLessThan(answer.indexOf("**Answers**"));
        assertThat(answer).contains("- A) 2").contains("1. 2: Duplicates are dropped.");
    }

    @Test
    void explainTopicUsesCourseMaterial() {
        TopicMaterial topic = new TopicMaterial(4, "Sets", "Core Data Structures",
                List.of(new LessonExcerpt("Sets, explained simply", "REMEDIAL", "A set is a bag that ignores duplicates.")), List.of());
        String answer = GroundedResponder.respond(new AssistantContext(AssistantMode.EXPLAIN_TOPIC, "", emptyLearner(), topic, null));
        assertThat(answer).contains("bag that ignores duplicates");
    }

    @Test
    void promptContainsOnlyRealDataAndGroundingRules() {
        LearnerSnapshot l = learnerWithData();
        String prompt = PromptBuilder.userPrompt(new AssistantContext(AssistantMode.STUDY_NEXT, "what next?", l, null, null));
        assertThat(prompt).contains("Cumulative score: 62.50% (15 of 24 questions correct across 5 quizzes)");
        assertThat(prompt).contains("Scope & Return Values: 1/4 correct (25.00%), WEAK");
        assertThat(prompt).contains("Student's message: what next?");

        String empty = PromptBuilder.userPrompt(new AssistantContext(AssistantMode.KNOWLEDGE_GAPS, "", emptyLearner(), null, null));
        assertThat(empty).contains("no quizzes submitted yet").contains("Topic performance: none recorded yet");

        assertThat(PromptBuilder.systemPrompt(LearnerTier.SLOW))
                .contains("Never invent")
                .contains("plain language");
    }

    @Test
    void truncatesLongLessonText() {
        String longText = "x".repeat(PromptBuilder.MAX_LESSON_CHARS + 50);
        assertThat(PromptBuilder.truncate(longText, PromptBuilder.MAX_LESSON_CHARS)).endsWith("[...]");
        assertThat(PromptBuilder.oneLine("a\n  b", 10)).isEqualTo("a b");
    }
}
