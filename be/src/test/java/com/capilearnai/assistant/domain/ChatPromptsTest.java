package com.capilearnai.assistant.domain;

import com.capilearnai.assistant.domain.ChatPrompts.PageMaterial;
import com.capilearnai.learning.domain.LearnerTier;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ChatPromptsTest {

    @Test
    void systemPromptNamesTheCourseAndForbidsInventedFacts() {
        String s = ChatPrompts.system("Biology", LearnerTier.SLOW, false, false);
        assertThat(s).contains("\"Biology\"").contains("ONLY come from").contains("plain language");
        assertThat(s).doesNotContain("TUTOR MODE").doesNotContain("UNSUBMITTED").doesNotContain("Python");
    }

    @Test
    void studyQuestionsFromOtherSubjectsAreAnsweredNotRefused() {
        String s = ChatPrompts.system("Python Programming", LearnerTier.AVERAGE, false, false);
        assertThat(s).contains("Help with ANY study question").contains("Never refuse a study question")
                .contains("never use LaTeX").contains("\\frac");
    }

    @Test
    void tutorModeAsksForHintsFirst() {
        assertThat(ChatPrompts.system("Bio", LearnerTier.TOP, true, false)).contains("TUTOR MODE").contains("hint");
    }

    @Test
    void openQuizTurnsOnTutorModeAndTheQuizLock() {
        String s = ChatPrompts.system("Bio", LearnerTier.AVERAGE, false, true);
        assertThat(s).contains("TUTOR MODE").contains("UNSUBMITTED graded quiz");
    }

    @Test
    void groundingIncludesDataTopicsAndMaterial() {
        String g = ChatPrompts.grounding("Cumulative score: 60%\n", new PageMaterial("Module 2: Respiration", "Mitochondria...", false),
                List.of("Glycolysis", "Krebs cycle"));
        assertThat(g).contains("STUDENT DATA").contains("60%").contains("Glycolysis, Krebs cycle")
                .contains("Module 2: Respiration").contains("Mitochondria...");
        assertThat(ChatPrompts.grounding("x", null, List.of())).doesNotContain("COURSE MATERIAL").doesNotContain("Topics in");
    }

    @Test
    void practiceTurnDescribesTheAnswer() {
        List<String> options = List.of("Chlorophyll", "Water", "Oxygen", "Glucose");
        assertThat(ChatPrompts.practiceTurn("Light", "What absorbs light?", options, null, 0)).contains("has not answered yet");
        assertThat(ChatPrompts.practiceTurn("Light", "What absorbs light?", options, 0, 0)).contains("answered A, which is correct");
        assertThat(ChatPrompts.practiceTurn("Light", "What absorbs light?", options, 2, 0))
                .contains("answered C, which is incorrect; the correct answer is A");
    }

    @Test
    void longTurnsAreTrimmed() {
        assertThat(ChatPrompts.trimTurn("x".repeat(5000))).hasSize(ChatPrompts.MAX_TURN_CHARS + 6).endsWith("[...]");
        assertThat(ChatPrompts.trimTurn("  short  ")).isEqualTo("short");
    }

    @Test
    void practicePromptAsksForOneQuestionAndAvoidsRepeats() {
        String p = ChatPrompts.practiceUser("Bio", "Module 1", "material", "Light", "EASY", List.of("What absorbs light?"));
        assertThat(p).contains("exactly 1 question of difficulty EASY").contains("\"Light\"").contains("Do not repeat")
                .contains("What absorbs light?");
        assertThat(ChatPrompts.practiceUser("Bio", "M1", "m", null, "HARD", List.of())).doesNotContain("Do not repeat").doesNotContain("Focus");
    }

    @Test
    void voiceModeAsksForShortPlainSpokenReplies() {
        String typed = ChatPrompts.system("Bio", LearnerTier.AVERAGE, false, false);
        String spoken = ChatPrompts.system("Bio", LearnerTier.AVERAGE, false, false, true);
        assertThat(typed).doesNotContain("VOICE MODE");
        assertThat(spoken).startsWith(typed.stripTrailing()).contains("VOICE MODE").contains("No Markdown").contains("under 70 words");
    }
}
