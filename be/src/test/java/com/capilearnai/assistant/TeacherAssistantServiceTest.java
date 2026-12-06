package com.capilearnai.assistant;

import com.capilearnai.ai.llm.LlmClient.ChatMessage;
import com.capilearnai.assistant.AssistantDtos.TeacherTurn;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TeacherAssistantServiceTest {

    @Test
    void keepsTheLastTwelveTurnsStartingWithTheTeacher() {
        List<TeacherTurn> turns = new ArrayList<>();
        for (int i = 1; i <= 15; i++) {
            turns.add(new TeacherTurn(i % 2 == 1 ? "user" : "assistant", "turn " + i));
        }
        List<ChatMessage> history = TeacherAssistantService.history(turns);
        // Turns 4..15 are the last twelve; turn 4 is an assistant turn, so it is dropped.
        assertThat(history).hasSize(11);
        assertThat(history.get(0)).isEqualTo(new ChatMessage("user", "turn 5"));
        assertThat(history.get(10)).isEqualTo(new ChatMessage("user", "turn 15"));
    }

    @Test
    void trimsLongTurnsAndSkipsEmptyOnes() {
        List<ChatMessage> history = TeacherAssistantService.history(List.of(
                new TeacherTurn("user", "x".repeat(3000)), new TeacherTurn("assistant", "  "), new TeacherTurn("user", "ok")));
        assertThat(history).hasSize(2);
        assertThat(history.get(0).content()).hasSize(1500 + " [...]".length()).endsWith("[...]");
        assertThat(TeacherAssistantService.history(null)).isEmpty();
    }
}
