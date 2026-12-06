package com.capilearnai.assistant;

import com.capilearnai.ai.AiQuizWriter;
import com.capilearnai.ai.MaterialDigestService;
import com.capilearnai.ai.domain.DraftQuestion;
import com.capilearnai.ai.llm.LlmClient;
import com.capilearnai.ai.llm.LlmClient.ChatMessage;
import com.capilearnai.ai.llm.LlmUnavailableException;
import com.capilearnai.assistant.AssistantDtos.ChatMessageView;
import com.capilearnai.assistant.AssistantDtos.ChatRequest;
import com.capilearnai.assistant.AssistantDtos.Conversation;
import com.capilearnai.assistant.AssistantDtos.PageContext;
import com.capilearnai.assistant.AssistantDtos.PracticeRequest;
import com.capilearnai.assistant.AssistantDtos.PracticeResult;
import com.capilearnai.assistant.AssistantDtos.PracticeView;
import com.capilearnai.assistant.AssistantDtos.TopicOption;
import com.capilearnai.assistant.AssistantMessage.Kind;
import com.capilearnai.assistant.AssistantMessage.Sender;
import com.capilearnai.assistant.AssistantMessage.Source;
import com.capilearnai.assistant.domain.ChatPrompts;
import com.capilearnai.assistant.domain.ChatPrompts.PageMaterial;
import com.capilearnai.assistant.domain.ChatPrompts.Turn;
import com.capilearnai.assistant.domain.LearnerSnapshot;
import com.capilearnai.assistant.domain.LearnerSnapshot.Mistake;
import com.capilearnai.assistant.domain.PromptBuilder;
import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.course.CourseModule;
import com.capilearnai.course.ModuleMaterial;
import com.capilearnai.course.Quiz;
import com.capilearnai.learning.domain.Difficulty;
import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.PersonalizationStatus;
import com.capilearnai.learning.domain.TopicAnalytics.Mastery;
import com.capilearnai.learning.domain.TopicAnalytics.TopicStat;
import com.capilearnai.learning.persistence.QuizAttempt;
import com.capilearnai.learning.service.LearnerState;
import com.capilearnai.learning.service.LearnerStateService;
import com.capilearnai.learning.service.PerformanceService;
import com.capilearnai.user.User;
import com.capilearnai.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The interactive study chat: conversations with memory, answers streamed by the caller, and practice
 * questions asked inside the chat. Practice answers never count toward the student's marks.
 *
 * Database work runs in short transactions; calls to the AI model happen outside them.
 */
@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern UUID_PATTERN = Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    static final int MEMORY_MESSAGES = 12;
    static final int HISTORY_MESSAGES = 100;
    static final int MAX_NOTES_CHARS = 3500;
    static final int MAX_PAGE_CHARS = 6000;
    static final int AVOID_REPEATS = 6;

    /** Stored with a practice question; the answer stays on the server until the student has chosen. */
    record PracticePayload(String topic, String prompt, List<String> options, int correctIndex, String explanation,
                           String difficulty, String moduleTitle, Integer answeredIndex) {
        PracticePayload withAnswer(int index) {
            return new PracticePayload(topic, prompt, options, correctIndex, explanation, difficulty, moduleTitle, index);
        }
    }

    /** Everything needed to stream one reply, gathered before the model is called. */
    public record Prepared(String conversationId, ChatMessageView userMessage, List<ChatMessage> prompt) {
    }

    private record PracticeSetup(User student, String conversationId, String courseTitle, String moduleTitle,
                                 String material, String focusTopic, Difficulty difficulty, List<String> avoid) {
    }

    private final PerformanceService performance;
    private final LearnerStateService learnerStates;
    private final AssistantContextFactory contexts;
    private final AssistantMessageRepository messages;
    private final UserRepository users;
    private final MaterialDigestService digests;
    private final AiQuizWriter quizWriter;
    private final LlmClient llm;
    private final TransactionTemplate tx;
    private final TransactionTemplate readTx;

    public ChatService(PerformanceService performance, LearnerStateService learnerStates, AssistantContextFactory contexts,
                       AssistantMessageRepository messages, UserRepository users, MaterialDigestService digests,
                       AiQuizWriter quizWriter, LlmClient llm, PlatformTransactionManager transactions) {
        this.performance = performance;
        this.learnerStates = learnerStates;
        this.contexts = contexts;
        this.messages = messages;
        this.users = users;
        this.digests = digests;
        this.quizWriter = quizWriter;
        this.llm = llm;
        this.tx = new TransactionTemplate(transactions);
        this.readTx = new TransactionTemplate(transactions);
        this.readTx.setReadOnly(true);
    }

    // ------------------------------------------------------------------ conversation

    /** The requested conversation, or the student's latest one in this course. */
    public Conversation conversation(Long studentId, Long courseId, String requestedId) {
        record Loaded(String id, List<ChatMessageView> views) {
        }
        Loaded loaded = readTx.execute(status -> {
            learnerStates.load(studentId, courseId); // checks the enrollment
            String id = validId(requestedId)
                    ? requestedId
                    : messages.latestConversationIds(studentId, courseId, PageRequest.of(0, 1)).stream().findFirst().orElse(null);
            if (id == null) {
                return new Loaded(UUID.randomUUID().toString(), List.of());
            }
            List<AssistantMessage> list = new ArrayList<>(messages.findConversation(studentId, courseId, id,
                    PageRequest.of(0, HISTORY_MESSAGES)));
            Collections.reverse(list);
            return new Loaded(id, list.stream().map(ChatService::toView).toList());
        });
        LlmClient.Status status = llm.status();
        return new Conversation(loaded.id(), loaded.views(), status.enabled() && status.available(), status.detail(), status.model());
    }

    /** Saves the student's message and builds the prompt (system rules, grounding data, memory, new message). */
    public Prepared prepare(Long studentId, ChatRequest request) {
        return tx.execute(status -> {
            LearnerState state = learnerStates.load(studentId, request.courseId());
            LearnerSnapshot learner = performance.snapshot(studentId, request.courseId());
            String conversationId = validId(request.conversationId()) ? request.conversationId() : UUID.randomUUID().toString();

            List<AssistantMessage> earlier = new ArrayList<>(messages.findConversation(studentId, request.courseId(),
                    conversationId, PageRequest.of(0, MEMORY_MESSAGES)));
            Collections.reverse(earlier);

            PageMaterial page = pageMaterial(studentId, state, request.context());
            List<String> topicNames = contexts.topics(studentId, request.courseId()).stream().map(TopicOption::name).toList();

            List<ChatMessage> prompt = new ArrayList<>();
            prompt.add(new ChatMessage("system", ChatPrompts.system(learner.courseTitle(), learner.tier(), request.tutorMode(),
                    page != null && page.quizInProgress(), request.voiceMode())));
            prompt.add(new ChatMessage("system", ChatPrompts.grounding(PromptBuilder.learnerBlock(learner), page, topicNames)));
            for (Turn turn : turns(earlier)) {
                prompt.add(new ChatMessage(turn.fromStudent() ? "user" : "assistant", turn.text()));
            }
            String text = request.message().strip();
            prompt.add(new ChatMessage("user", text));

            User student = users.getReferenceById(studentId);
            AssistantMessage saved = messages.save(AssistantMessage.chat(student, request.courseId(), conversationId,
                    Sender.USER, text, Source.USER));
            return new Prepared(conversationId, toView(saved), List.copyOf(prompt));
        });
    }

    /** Stores the assistant's reply once it has finished (or was stopped part way). */
    public ChatMessageView saveReply(Long studentId, Long courseId, String conversationId, String content) {
        return tx.execute(status -> toView(messages.save(AssistantMessage.chat(users.getReferenceById(studentId), courseId,
                conversationId, Sender.ASSISTANT, content, Source.AI))));
    }

    static List<Turn> turns(List<AssistantMessage> earlier) {
        List<Turn> turns = new ArrayList<>();
        for (AssistantMessage m : earlier) {
            if (m.getKind() == Kind.PRACTICE) {
                readPayload(m).ifPresent(p -> turns.add(new Turn(false, ChatPrompts.trimTurn(ChatPrompts.practiceTurn(
                        p.topic(), p.prompt(), p.options(), p.answeredIndex(), p.correctIndex())))));
            } else {
                turns.add(new Turn(m.getSender() == Sender.USER, ChatPrompts.trimTurn(m.getContent())));
            }
        }
        return turns;
    }

    /** Material from the module or quiz the student has open, if they can access it. */
    private PageMaterial pageMaterial(Long studentId, LearnerState state, PageContext context) {
        if (context == null) {
            return null;
        }
        if (context.quizId() != null) {
            for (CourseModule module : state.modules()) {
                for (Quiz quiz : state.quizzesOf(module)) {
                    if (!quiz.getId().equals(context.quizId()) || !state.canAccess(quiz)) {
                        continue;
                    }
                    Optional<QuizAttempt> attempt = state.attemptFor(quiz);
                    if (attempt.isEmpty()) {
                        return new PageMaterial("Module " + module.getPosition() + " quiz \"" + quiz.getTitle()
                                + "\" (in progress, not submitted)", moduleText(state, module), true);
                    }
                    StringBuilder sb = new StringBuilder();
                    for (Mistake m : performance.mistakesForAttempt(studentId, attempt.get().getId())) {
                        sb.append("Question [").append(m.topicName()).append("]: ").append(m.prompt()).append('\n')
                          .append("Student chose: ").append(m.selectedAnswer()).append('\n')
                          .append("Correct answer: ").append(m.correctAnswer()).append('\n')
                          .append("Explanation: ").append(m.explanation()).append("\n\n");
                    }
                    String label = "Submitted quiz \"" + quiz.getTitle() + "\" (score " + attempt.get().getScorePercent().toPlainString()
                            + "%). " + (sb.isEmpty() ? "All answers were correct." : "Incorrect answers are listed in the material.");
                    return new PageMaterial(label, sb.toString(), false);
                }
            }
            return null;
        }
        if (context.modulePosition() != null) {
            return state.moduleAt(context.modulePosition())
                    .filter(state::isUnlocked)
                    .map(m -> new PageMaterial("Module " + m.getPosition() + ": " + m.getTitle(), moduleText(state, m), false))
                    .orElse(null);
        }
        return null;
    }

    private static String moduleText(LearnerState state, CourseModule module) {
        StringBuilder sb = new StringBuilder();
        state.personalizationOf(module)
                .filter(p -> p.getStatus() == PersonalizationStatus.READY && p.getContent() != null)
                .ifPresent(p -> sb.append("--- The student's personalised notes ---\n").append(cut(p.getContent(), MAX_NOTES_CHARS)).append("\n\n"));
        for (ModuleMaterial m : state.materialsOf(module)) {
            if (sb.length() >= MAX_PAGE_CHARS) {
                break;
            }
            if (m.getContent() != null && !m.getContent().isBlank()) {
                sb.append("--- ").append(m.getTitle()).append(" ---\n")
                  .append(cut(m.getContent(), MAX_PAGE_CHARS - sb.length())).append("\n\n");
            }
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ practice

    /** Writes one practice question with the AI and adds it to the conversation. */
    public ChatMessageView practice(Long studentId, PracticeRequest request) {
        PracticeSetup setup = readTx.execute(status -> practiceSetup(studentId, request));
        List<DraftQuestion> drafted;
        try {
            drafted = quizWriter.write(ChatPrompts.practiceUser(setup.courseTitle(), setup.moduleTitle(), setup.material(),
                    setup.focusTopic(), setup.difficulty().name(), setup.avoid()), 1, fallbackTopic(setup), setup.difficulty());
        } catch (LlmUnavailableException e) {
            log.warn("Practice question failed for student {}: {}", studentId, e.getMessage());
            throw ApiException.serviceUnavailable(ErrorCodes.AI_UNAVAILABLE,
                    "Couldn't write a practice question right now: " + e.getMessage().replace(" or write the questions yourself", ""));
        }
        DraftQuestion q = drafted.get(0);
        PracticePayload payload = new PracticePayload(q.topic(), q.prompt(), q.options(), q.correctIndex(), q.explanation(),
                q.difficulty().name(), setup.moduleTitle(), null);
        return tx.execute(status -> toView(messages.save(AssistantMessage.practice(users.getReferenceById(studentId),
                request.courseId(), setup.conversationId(), q.prompt(), writePayload(payload)))));
    }

    private PracticeSetup practiceSetup(Long studentId, PracticeRequest request) {
        LearnerState state = learnerStates.load(studentId, request.courseId());
        LearnerSnapshot learner = performance.snapshot(studentId, request.courseId());
        String conversationId = validId(request.conversationId()) ? request.conversationId() : UUID.randomUUID().toString();

        CourseModule module = null;
        String focus = null;
        if (request.topicId() != null) {
            TopicOption topic = contexts.topics(studentId, request.courseId()).stream()
                    .filter(t -> t.id().equals(request.topicId())).findFirst()
                    .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "That topic isn't in a module you can open."));
            module = state.moduleAt(topic.modulePosition()).orElseThrow();
            focus = topic.name();
        }
        PageContext ctx = request.context();
        if (module == null && ctx != null && ctx.modulePosition() != null) {
            module = state.moduleAt(ctx.modulePosition()).filter(state::isUnlocked).orElse(null);
        }
        if (module == null && ctx != null && ctx.quizId() != null) {
            // Never quiz the student on a module while they take its graded quiz; use the quiz's module only once submitted.
            module = state.modules().stream()
                    .filter(m -> state.quizzesOf(m).stream().anyMatch(qz -> qz.getId().equals(ctx.quizId()) && state.attemptFor(qz).isPresent()))
                    .findFirst().orElse(null);
        }
        List<TopicStat> weak = learner.topics().stream()
                .filter(t -> t.mastery() == Mastery.WEAK)
                .sorted(Comparator.comparing(TopicStat::percent))
                .toList();
        if (module == null && !weak.isEmpty()) {
            TopicStat weakest = weak.get(0);
            module = state.moduleAt(weakest.modulePosition()).filter(state::isUnlocked).orElse(null);
            focus = module == null ? null : weakest.topicName();
        }
        if (module == null) {
            module = state.currentModule().orElseGet(() -> state.moduleAt(1).orElseThrow());
        }
        if (focus == null) {
            final int position = module.getPosition();
            focus = weak.stream().filter(t -> t.modulePosition() == position).map(TopicStat::topicName).findFirst().orElse(null);
        }

        String material = digests.forModule(module.getId()).text();
        if (material == null || material.isBlank()) {
            throw ApiException.badRequest(ErrorCodes.NO_MATERIAL,
                    "Module " + module.getPosition() + " has no material to practise from yet.");
        }
        List<String> avoid = new ArrayList<>();
        for (AssistantMessage m : messages.findConversation(studentId, request.courseId(), conversationId, PageRequest.of(0, 40))) {
            if (m.getKind() == Kind.PRACTICE && avoid.size() < AVOID_REPEATS) {
                avoid.add(m.getContent());
            }
        }
        return new PracticeSetup(users.getReferenceById(studentId), conversationId, learner.courseTitle(),
                "Module " + module.getPosition() + ": " + module.getTitle(), material, focus, difficultyFor(learner.tier()), avoid);
    }

    static Difficulty difficultyFor(LearnerTier tier) {
        return switch (tier) {
            case TOP -> Difficulty.HARD;
            case AVERAGE -> Difficulty.MEDIUM;
            case SLOW, UNCLASSIFIED -> Difficulty.EASY;
        };
    }

    private static String fallbackTopic(PracticeSetup setup) {
        return setup.focusTopic() != null ? setup.focusTopic() : setup.moduleTitle();
    }

    /** Checks the student's choice. Each practice question can be answered once. */
    public PracticeResult answer(Long studentId, Long messageId, int optionIndex) {
        return tx.execute(status -> {
            AssistantMessage m = messages.findOwned(messageId, studentId)
                    .filter(x -> x.getKind() == Kind.PRACTICE)
                    .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "Practice question not found."));
            PracticePayload p = readPayload(m)
                    .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "Practice question not found."));
            if (p.answeredIndex() != null) {
                throw ApiException.conflict(ErrorCodes.PRACTICE_ANSWERED, "You've already answered this question.");
            }
            if (optionIndex < 0 || optionIndex >= p.options().size()) {
                throw ApiException.badRequest(ErrorCodes.VALIDATION_FAILED, "Choose one of the options.");
            }
            m.updatePayload(writePayload(p.withAnswer(optionIndex)));
            return new PracticeResult(optionIndex == p.correctIndex(), p.correctIndex(), p.explanation(), toView(m));
        });
    }

    // ------------------------------------------------------------------ helpers

    static ChatMessageView toView(AssistantMessage m) {
        PracticeView practice = null;
        if (m.getKind() == Kind.PRACTICE) {
            practice = readPayload(m).map(p -> {
                boolean answered = p.answeredIndex() != null;
                return new PracticeView(p.topic(), p.prompt(), p.options(), p.difficulty(), p.answeredIndex(),
                        answered ? p.correctIndex() : null, answered ? p.explanation() : null,
                        answered ? p.answeredIndex() == p.correctIndex() : null);
            }).orElse(null);
        }
        return new ChatMessageView(m.getId(), m.getSender().name(), m.getKind().name(), m.getContent(), m.getSource().name(),
                m.getCreatedAt().toString(), practice);
    }

    static Optional<PracticePayload> readPayload(AssistantMessage m) {
        if (m.getPayload() == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(JSON.readValue(m.getPayload(), PracticePayload.class));
        } catch (JacksonException e) {
            log.warn("Unreadable practice payload on message {}", m.getId());
            return Optional.empty();
        }
    }

    private static String writePayload(PracticePayload p) {
        return JSON.writeValueAsString(p);
    }

    static boolean validId(String id) {
        return id != null && UUID_PATTERN.matcher(id).matches();
    }

    private static String cut(String text, int max) {
        if (max <= 0) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max) + "\n[...]";
    }
}
