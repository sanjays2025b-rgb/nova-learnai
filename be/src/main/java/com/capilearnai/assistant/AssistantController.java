package com.capilearnai.assistant;

import com.capilearnai.ai.llm.LlmClient;
import com.capilearnai.ai.llm.LlmUnavailableException;
import com.capilearnai.assistant.AssistantDtos.AskRequest;
import com.capilearnai.assistant.AssistantDtos.ChatMessageView;
import com.capilearnai.assistant.AssistantDtos.ChatRequest;
import com.capilearnai.assistant.AssistantDtos.Conversation;
import com.capilearnai.assistant.AssistantDtos.PracticeAnswer;
import com.capilearnai.assistant.AssistantDtos.PracticeRequest;
import com.capilearnai.assistant.AssistantDtos.PracticeResult;
import com.capilearnai.assistant.AssistantDtos.HistoryItem;
import com.capilearnai.assistant.AssistantDtos.Reply;
import com.capilearnai.assistant.AssistantDtos.Status;
import com.capilearnai.assistant.AssistantDtos.TopicOption;
import com.capilearnai.common.ApiResponse;
import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

@RestController
@RequestMapping("/api/student/assistant")
public class AssistantController {

    private static final Logger log = LoggerFactory.getLogger(AssistantController.class);

    private final AssistantService assistant;
    private final AssistantContextFactory contexts;
    private final ChatService chat;
    private final LlmClient llm;
    private final Executor chatExecutor;

    static final long STREAM_TIMEOUT_MS = 330_000;

    public AssistantController(AssistantService assistant, AssistantContextFactory contexts, ChatService chat, LlmClient llm,
                               @Qualifier("chatTaskExecutor") Executor chatExecutor) {
        this.assistant = assistant;
        this.contexts = contexts;
        this.chat = chat;
        this.llm = llm;
        this.chatExecutor = chatExecutor;
    }

    // ------------------------------------------------------------------ interactive chat

    @GetMapping("/conversation")
    public ApiResponse<Conversation> conversation(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam Long courseId,
                                                  @RequestParam(required = false) String conversationId) {
        return ApiResponse.ok(chat.conversation(user.id(), courseId, conversationId));
    }

    /**
     * Streams the reply as Server-Sent Events, or as NDJSON when the client asks for {@code application/x-ndjson}
     * (see {@link ChatStream}): {@code start} (conversation id and the saved student message),
     * {@code delta} (text as it is written), then {@code done} (the saved reply) or {@code error}.
     * Problems found before streaming starts (validation, not enrolled, AI offline) are normal JSON errors.
     */
    @PostMapping(value = "/chat", produces = {MediaType.TEXT_EVENT_STREAM_VALUE, "application/x-ndjson", MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<ResponseBodyEmitter> chat(@AuthenticationPrincipal AuthenticatedUser user,
                                                    @RequestHeader(value = HttpHeaders.ACCEPT, required = false) String accept,
                                                    @Valid @RequestBody ChatRequest request) {
        LlmClient.Status status = llm.status();
        if (!status.enabled() || !status.available()) {
            throw ApiException.serviceUnavailable(ErrorCodes.AI_UNAVAILABLE, "The AI study assistant is offline: " + status.detail());
        }
        ChatService.Prepared prepared = chat.prepare(user.id(), request);
        Long studentId = user.id();
        ChatStream sse = ChatStream.forAccept(accept, STREAM_TIMEOUT_MS);
        chatExecutor.execute(() -> {
            StringBuilder text = new StringBuilder();
            try {
                sse.event("start", Map.of("conversationId", prepared.conversationId(), "userMessage", prepared.userMessage(),
                        "model", status.model() == null ? "" : status.model()));
                llm.chatStream(prepared.prompt(), delta -> {
                    text.append(delta);
                    sse.event("delta", Map.of("text", delta));
                });
                ChatMessageView saved = chat.saveReply(studentId, request.courseId(), prepared.conversationId(), text.toString().strip());
                sse.event("done", Map.of("message", saved));
            } catch (ChatStream.ClientGone e) {
                // The student pressed Stop or closed the page: keep what was written so the chat stays coherent.
                if (!text.toString().isBlank()) {
                    chat.saveReply(studentId, request.courseId(), prepared.conversationId(), text.toString().strip() + "\n\n*(stopped)*");
                }
            } catch (LlmUnavailableException e) {
                log.warn("Chat reply failed for student {}: {}", studentId, e.getMessage());
                if (!text.toString().isBlank()) {
                    chat.saveReply(studentId, request.courseId(), prepared.conversationId(), text.toString().strip() + "\n\n*(interrupted)*");
                }
                try {
                    sse.event("error", Map.of("code", ErrorCodes.AI_UNAVAILABLE, "message", e.getMessage()));
                } catch (ChatStream.ClientGone ignored) {
                    // nobody left to tell
                }
            } catch (RuntimeException e) {
                log.error("Chat reply failed for student {}", studentId, e);
                try {
                    sse.event("error", Map.of("code", ErrorCodes.INTERNAL_ERROR, "message", "Something went wrong while answering. Try again."));
                } catch (ChatStream.ClientGone ignored) {
                    // nobody left to tell
                }
            } finally {
                sse.complete();
            }
        });
        return sse.response();
    }

    @PostMapping("/practice")
    public ResponseEntity<ApiResponse<ChatMessageView>> practice(@AuthenticationPrincipal AuthenticatedUser user,
                                                                 @Valid @RequestBody PracticeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(chat.practice(user.id(), request)));
    }

    @PostMapping("/practice/{messageId}/answer")
    public ApiResponse<PracticeResult> answer(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long messageId,
                                              @Valid @RequestBody PracticeAnswer request) {
        return ApiResponse.ok(chat.answer(user.id(), messageId, request.optionIndex()));
    }

    // ------------------------------------------------------------------ one-shot questions (earlier version)

    @PostMapping("/messages")
    public ApiResponse<Reply> ask(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody AskRequest request) {
        return ApiResponse.ok(assistant.ask(user.id(), request));
    }

    @GetMapping("/messages")
    public ApiResponse<List<HistoryItem>> history(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam Long courseId) {
        return ApiResponse.ok(assistant.history(user.id(), courseId));
    }

    @GetMapping("/status")
    public ApiResponse<Status> status() {
        return ApiResponse.ok(assistant.status());
    }

    @GetMapping("/topics")
    public ApiResponse<List<TopicOption>> topics(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam Long courseId) {
        return ApiResponse.ok(contexts.topics(user.id(), courseId));
    }
}
