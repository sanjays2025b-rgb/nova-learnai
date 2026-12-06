package com.capilearnai.assistant;

import com.capilearnai.assistant.AssistantDtos.ChatMessageView;
import com.capilearnai.assistant.ChatService.PracticePayload;
import com.capilearnai.assistant.domain.ChatPrompts.Turn;
import com.capilearnai.learning.domain.Difficulty;
import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.support.Fixtures;
import com.capilearnai.user.User;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ChatServiceTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final User student = Fixtures.student(1, "Asha");

    private AssistantMessage practice(Integer answered) {
        PracticePayload p = new PracticePayload("Light", "What absorbs light?", List.of("Chlorophyll", "Water", "Oxygen", "Glucose"),
                0, "Chlorophyll absorbs light.", "EASY", "Module 1", answered);
        AssistantMessage m = AssistantMessage.practice(student, 5L, "c", p.prompt(), JSON.writeValueAsString(p));
        ReflectionTestUtils.setField(m, "id", 9L);
        return m;
    }

    @Test
    void unansweredPracticeHidesTheAnswer() {
        ChatMessageView v = ChatService.toView(practice(null));
        assertThat(v.kind()).isEqualTo("PRACTICE");
        assertThat(v.practice().options()).hasSize(4);
        assertThat(v.practice().correctIndex()).isNull();
        assertThat(v.practice().explanation()).isNull();
        assertThat(v.practice().correct()).isNull();
    }

    @Test
    void answeredPracticeShowsResult() {
        ChatMessageView v = ChatService.toView(practice(2));
        assertThat(v.practice().answeredIndex()).isEqualTo(2);
        assertThat(v.practice().correctIndex()).isZero();
        assertThat(v.practice().correct()).isFalse();
        assertThat(v.practice().explanation()).contains("Chlorophyll");
    }

    @Test
    void memoryTurnsKeepOrderRolesAndPractice() {
        AssistantMessage q = AssistantMessage.chat(student, 5L, "c", AssistantMessage.Sender.USER, "What is light?", AssistantMessage.Source.USER);
        AssistantMessage a = AssistantMessage.chat(student, 5L, "c", AssistantMessage.Sender.ASSISTANT, "Energy.", AssistantMessage.Source.AI);
        List<Turn> turns = ChatService.turns(List.of(q, a, practice(1)));
        assertThat(turns).extracting(Turn::fromStudent).containsExactly(true, false, false);
        assertThat(turns.get(2).text()).contains("[Practice question on Light]").contains("answered B, which is incorrect");
    }

    @Test
    void conversationIdsMustBeUuids() {
        assertThat(ChatService.validId("3f1c2a4e-1b2c-4d5e-8f90-123456789abc")).isTrue();
        assertThat(ChatService.validId("../../etc")).isFalse();
        assertThat(ChatService.validId(null)).isFalse();
    }

    @Test
    void practiceDifficultyFollowsTheLevel() {
        assertThat(ChatService.difficultyFor(LearnerTier.TOP)).isEqualTo(Difficulty.HARD);
        assertThat(ChatService.difficultyFor(LearnerTier.AVERAGE)).isEqualTo(Difficulty.MEDIUM);
        assertThat(ChatService.difficultyFor(LearnerTier.SLOW)).isEqualTo(Difficulty.EASY);
        assertThat(ChatService.difficultyFor(LearnerTier.UNCLASSIFIED)).isEqualTo(Difficulty.EASY);
    }
}
