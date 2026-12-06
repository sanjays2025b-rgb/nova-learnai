package com.capilearnai.assistant;

import java.util.List;

import com.capilearnai.assistant.domain.AssistantMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Size;

public final class AssistantDtos {

    private AssistantDtos() {
    }

    /**
     * @param topicId   required for EXPLAIN_TOPIC and PRACTICE_QUESTIONS
     * @param attemptId required for EXPLAIN_MISTAKES
     */
    public record AskRequest(
            @NotNull(message = "courseId is required") Long courseId,
            @NotNull(message = "mode is required") AssistantMode mode,
            @Size(max = 2000, message = "Message must be at most 2000 characters") String message,
            Long topicId,
            Long attemptId) {
    }

    /**
     * @param source "AI" when the language model answered, "RULES" when the answer was built from platform data
     * @param notice set when the AI model was unavailable and a grounded answer was returned instead
     */
    public record Reply(Long id, AssistantMode mode, String content, String source, String model, String notice, String createdAt) {
    }

    public record HistoryItem(Long id, String sender, AssistantMode mode, String content, String source, String createdAt) {
    }

    public record Status(boolean enabled, boolean available, String provider, String model, String detail) {
    }

    public record TopicOption(Long id, String name, int modulePosition, String moduleTitle) {
    }

    // ------------------------------------------------------------------ interactive chat

    /** Where the student is in the app, so answers can use that module's material. */
    public record PageContext(Integer modulePosition, Long quizId) {
    }

    public record ChatRequest(
            @NotNull(message = "courseId is required") Long courseId,
            @Size(max = 36, message = "conversationId is too long") String conversationId,
            @NotBlank(message = "Type a message") @Size(max = 2000, message = "Message must be at most 2000 characters") String message,
            boolean tutorMode,
            PageContext context,
            /** The student is talking out loud: the reply is short and plain, to be read aloud. Optional. */
            Boolean voice) {

        public ChatRequest(Long courseId, String conversationId, String message, boolean tutorMode, PageContext context) {
            this(courseId, conversationId, message, tutorMode, context, false);
        }

        public boolean voiceMode() {
            return Boolean.TRUE.equals(voice);
        }
    }

    public record PracticeRequest(
            @NotNull(message = "courseId is required") Long courseId,
            @Size(max = 36, message = "conversationId is too long") String conversationId,
            Long topicId,
            PageContext context) {
    }

    public record PracticeAnswer(@NotNull(message = "Choose an answer") @Min(0) @Max(5) Integer optionIndex) {
    }

    /** A practice question as the student sees it; the answer is only included once they have answered. */
    public record PracticeView(String topic, String prompt, List<String> options, String difficulty,
                               Integer answeredIndex, Integer correctIndex, String explanation, Boolean correct) {
    }

    public record ChatMessageView(Long id, String role, String kind, String content, String source, String createdAt,
                                  PracticeView practice) {
    }

    public record Conversation(String conversationId, List<ChatMessageView> messages, boolean aiAvailable, String aiDetail,
                               String model) {
    }

    public record PracticeResult(boolean correct, int correctIndex, String explanation, ChatMessageView message) {
    }

    // ------------------------------------------------------------------ teacher assistant

    /** One earlier message of a teacher's chat. Teacher chats are not stored; the browser sends recent turns. */
    public record TeacherTurn(
            @NotNull(message = "role is required") @Pattern(regexp = "user|assistant",
                    message = "role must be user or assistant") String role,
            @NotNull(message = "content is required") @Size(max = 4000, message = "A message in the history is too long") String content) {
    }

    public record TeacherChatRequest(
            @NotBlank(message = "Type a message") @Size(max = 2000, message = "Message must be at most 2000 characters") String message,
            @Valid @Size(max = 40, message = "Too much history") List<TeacherTurn> history,
            /** The course the teacher has open, if any: its students are listed one by one. */
            Long courseId,
            /** Optional: the teacher is talking out loud. */
            Boolean voice) {

        public boolean voiceMode() {
            return Boolean.TRUE.equals(voice);
        }
    }

    public record TeacherAssistantStatus(boolean aiAvailable, String detail, String model) {
    }
}
