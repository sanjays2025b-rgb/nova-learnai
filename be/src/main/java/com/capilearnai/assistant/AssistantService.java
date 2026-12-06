package com.capilearnai.assistant;

import com.capilearnai.assistant.AssistantDtos.AskRequest;
import com.capilearnai.assistant.AssistantDtos.HistoryItem;
import com.capilearnai.assistant.AssistantDtos.Reply;
import com.capilearnai.assistant.AssistantDtos.Status;
import com.capilearnai.assistant.AssistantMessage.Sender;
import com.capilearnai.assistant.AssistantMessage.Source;
import com.capilearnai.assistant.domain.AssistantContext;
import com.capilearnai.assistant.domain.AssistantMode;
import com.capilearnai.assistant.domain.GroundedResponder;
import com.capilearnai.assistant.domain.PromptBuilder;
import com.capilearnai.ai.llm.LlmClient;
import com.capilearnai.ai.llm.LlmClient.ChatMessage;
import com.capilearnai.ai.llm.LlmUnavailableException;
import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.user.User;
import com.capilearnai.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The AI study assistant.
 *
 * Flow: gather grounding data (read transaction) -> ask the language model outside any
 * transaction -> persist the exchange. If the model is disabled or fails, a deterministic
 * answer built only from platform data is returned instead, and the reply says so.
 */
@Service
public class AssistantService {

    private static final Logger log = LoggerFactory.getLogger(AssistantService.class);
    static final int HISTORY_LIMIT = 50;

    private final AssistantContextFactory contexts;
    private final LlmClient llm;
    private final AssistantMessageRepository messages;
    private final UserRepository users;

    public AssistantService(AssistantContextFactory contexts, LlmClient llm, AssistantMessageRepository messages,
                            UserRepository users) {
        this.contexts = contexts;
        this.llm = llm;
        this.messages = messages;
        this.users = users;
    }

    public Reply ask(Long studentId, AskRequest request) {
        if (request.mode() == AssistantMode.GENERAL && (request.message() == null || request.message().isBlank())) {
            throw ApiException.badRequest(ErrorCodes.VALIDATION_FAILED, "Type a question for the assistant.");
        }
        // Also verifies the student is enrolled in the course.
        AssistantContext context = contexts.build(studentId, request);

        String content;
        Source source;
        String model = null;
        String notice = null;
        LlmClient.Status status = llm.status();
        if (status.enabled() && status.available()) {
            try {
                List<ChatMessage> prompt = List.of(
                        new ChatMessage("system", PromptBuilder.systemPrompt(context.learner().tier())),
                        new ChatMessage("user", PromptBuilder.userPrompt(context)));
                content = llm.chat(prompt);
                source = Source.AI;
                model = status.model();
            } catch (LlmUnavailableException e) {
                log.warn("AI model failed for student {} ({}); returning grounded answer: {}", studentId, request.mode(), e.getMessage());
                content = GroundedResponder.respond(context);
                source = Source.RULES;
                notice = "The AI model didn't respond (" + e.getMessage() + "). This answer was built from your course data.";
            }
        } else {
            content = GroundedResponder.respond(context);
            source = Source.RULES;
            notice = status.enabled()
                    ? "The AI model is unavailable (" + status.detail() + "). This answer was built from your course data."
                    : null;
        }

        User student = users.getReferenceById(studentId);
        String userText = request.message() == null || request.message().isBlank() ? label(request.mode()) : request.message().trim();
        messages.save(new AssistantMessage(student, request.courseId(), Sender.USER, request.mode(), userText, Source.USER));
        AssistantMessage saved = messages.save(new AssistantMessage(student, request.courseId(), Sender.ASSISTANT, request.mode(), content, source));
        return new Reply(saved.getId(), saved.getMode(), saved.getContent(), source.name(), model, notice, saved.getCreatedAt().toString());
    }

    public List<HistoryItem> history(Long studentId, Long courseId) {
        List<AssistantMessage> recent = new ArrayList<>(messages.findRecent(studentId, courseId, PageRequest.of(0, HISTORY_LIMIT)));
        Collections.reverse(recent);
        List<HistoryItem> items = new ArrayList<>(recent.size());
        for (AssistantMessage m : recent) {
            items.add(new HistoryItem(m.getId(), m.getSender().name(), m.getMode(), m.getContent(), m.getSource().name(),
                    m.getCreatedAt().toString()));
        }
        return items;
    }

    public Status status() {
        LlmClient.Status s = llm.status();
        return new Status(s.enabled(), s.available(), s.provider(), s.model(), s.detail());
    }

    static String label(AssistantMode mode) {
        return switch (mode) {
            case EXPLAIN_TOPIC -> "Explain this topic";
            case PRACTICE_QUESTIONS -> "Give me practice questions";
            case EXPLAIN_MISTAKES -> "Explain my mistakes";
            case KNOWLEDGE_GAPS -> "What are my knowledge gaps?";
            case STUDY_NEXT -> "What should I study next?";
            case GENERAL -> "Question";
        };
    }
}
