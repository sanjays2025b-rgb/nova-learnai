package com.capilearnai.assistant;

import com.capilearnai.ai.llm.LlmClient;
import com.capilearnai.ai.llm.LlmClient.ChatMessage;
import com.capilearnai.ai.llm.LlmUnavailableException;
import com.capilearnai.assistant.AssistantDtos.TeacherAssistantStatus;
import com.capilearnai.assistant.AssistantDtos.TeacherChatRequest;
import com.capilearnai.common.ApiResponse;
import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/** The teacher's NOVA assistant: questions about their own classes, answered from their marks data. */
@RestController
@RequestMapping("/api/teacher/assistant")
public class TeacherAssistantController {

    private static final Logger log = LoggerFactory.getLogger(TeacherAssistantController.class);

    private final TeacherAssistantService service;
    private final LlmClient llm;
    private final Executor chatExecutor;

    public TeacherAssistantController(TeacherAssistantService service, LlmClient llm,
                                      @Qualifier("chatTaskExecutor") Executor chatExecutor) {
        this.service = service;
        this.llm = llm;
        this.chatExecutor = chatExecutor;
    }

    @GetMapping("/status")
    public ApiResponse<TeacherAssistantStatus> status() {
        LlmClient.Status s = llm.status();
        return ApiResponse.ok(new TeacherAssistantStatus(s.enabled() && s.available(), s.detail(), s.model()));
    }

    /**
     * Streams the reply like the student chat (NDJSON or Server-Sent Events): {@code start}, {@code delta},
     * then {@code done} ({@code message.content}) or {@code error}. Problems found before streaming starts
     * (validation, a course that is not theirs, AI offline) are normal JSON errors.
     */
    @PostMapping(value = "/chat", produces = {MediaType.TEXT_EVENT_STREAM_VALUE, "application/x-ndjson", MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<ResponseBodyEmitter> chat(@AuthenticationPrincipal AuthenticatedUser user,
                                                    @RequestHeader(value = HttpHeaders.ACCEPT, required = false) String accept,
                                                    @Valid @RequestBody TeacherChatRequest request) {
        LlmClient.Status status = llm.status();
        if (!status.enabled() || !status.available()) {
            throw ApiException.serviceUnavailable(ErrorCodes.AI_UNAVAILABLE, "The AI assistant is offline: " + status.detail());
        }
        List<ChatMessage> prompt = service.prompt(user.id(), request);
        ChatStream stream = ChatStream.forAccept(accept, AssistantController.STREAM_TIMEOUT_MS);
        Long teacherId = user.id();
        chatExecutor.execute(() -> {
            StringBuilder text = new StringBuilder();
            try {
                stream.event("start", Map.of("model", status.model() == null ? "" : status.model()));
                llm.chatStream(prompt, delta -> {
                    text.append(delta);
                    stream.event("delta", Map.of("text", delta));
                });
                stream.event("done", Map.of("message", Map.of("role", "ASSISTANT", "content", text.toString().strip())));
            } catch (ChatStream.ClientGone e) {
                // The teacher pressed Stop or closed the page.
            } catch (LlmUnavailableException e) {
                log.warn("Teacher assistant reply failed for teacher {}: {}", teacherId, e.getMessage());
                tell(stream, ErrorCodes.AI_UNAVAILABLE, e.getMessage());
            } catch (RuntimeException e) {
                log.error("Teacher assistant reply failed for teacher {}", teacherId, e);
                tell(stream, ErrorCodes.INTERNAL_ERROR, "Something went wrong while answering. Try again.");
            } finally {
                stream.complete();
            }
        });
        return stream.response();
    }

    private static void tell(ChatStream stream, String code, String message) {
        try {
            stream.event("error", Map.of("code", code, "message", message));
        } catch (ChatStream.ClientGone ignored) {
            // nobody left to tell
        }
    }
}
