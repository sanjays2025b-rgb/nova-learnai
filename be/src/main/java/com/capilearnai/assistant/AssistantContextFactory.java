package com.capilearnai.assistant;

import com.capilearnai.assistant.AssistantDtos.AskRequest;
import com.capilearnai.assistant.AssistantDtos.TopicOption;
import com.capilearnai.assistant.domain.AssistantContext;
import com.capilearnai.assistant.domain.AssistantMode;
import com.capilearnai.assistant.domain.LearnerSnapshot;
import com.capilearnai.assistant.domain.LearnerSnapshot.LessonExcerpt;
import com.capilearnai.assistant.domain.LearnerSnapshot.Mistake;
import com.capilearnai.assistant.domain.LearnerSnapshot.ReviewQuestion;
import com.capilearnai.assistant.domain.LearnerSnapshot.TopicMaterial;
import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.course.AnswerOption;
import com.capilearnai.course.CourseModule;
import com.capilearnai.course.ModuleMaterial;
import com.capilearnai.course.Question;
import com.capilearnai.course.Topic;
import com.capilearnai.course.TopicRepository;
import com.capilearnai.learning.domain.PersonalizationStatus;
import com.capilearnai.learning.persistence.AttemptAnswer;
import com.capilearnai.learning.persistence.AttemptAnswerRepository;
import com.capilearnai.learning.service.LearnerState;
import com.capilearnai.learning.service.LearnerStateService;
import com.capilearnai.learning.service.PerformanceService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Gathers the grounding data for an assistant request inside one read-only transaction. */
@Service
public class AssistantContextFactory {

    static final int MAX_REVIEW_QUESTIONS = 5;
    static final int MAX_MATERIAL_CHARS = 6000;

    private final PerformanceService performance;
    private final LearnerStateService learnerStates;
    private final TopicRepository topics;
    private final AttemptAnswerRepository attemptAnswers;

    public AssistantContextFactory(PerformanceService performance, LearnerStateService learnerStates, TopicRepository topics,
                                   AttemptAnswerRepository attemptAnswers) {
        this.performance = performance;
        this.learnerStates = learnerStates;
        this.topics = topics;
        this.attemptAnswers = attemptAnswers;
    }

    @Transactional(readOnly = true)
    public AssistantContext build(Long studentId, AskRequest request) {
        LearnerSnapshot learner = performance.snapshot(studentId, request.courseId());
        AssistantMode mode = request.mode();

        TopicMaterial topic = null;
        if (mode == AssistantMode.EXPLAIN_TOPIC || mode == AssistantMode.PRACTICE_QUESTIONS) {
            if (request.topicId() == null) {
                throw ApiException.badRequest(ErrorCodes.VALIDATION_FAILED, "Choose a topic for this request.");
            }
            topic = topicMaterial(studentId, request.courseId(), request.topicId());
        }

        List<Mistake> mistakes = List.of();
        if (mode == AssistantMode.EXPLAIN_MISTAKES) {
            if (request.attemptId() == null) {
                throw ApiException.badRequest(ErrorCodes.VALIDATION_FAILED, "Choose a quiz attempt to review.");
            }
            mistakes = performance.mistakesForAttempt(studentId, request.attemptId());
        }
        return new AssistantContext(mode, request.message(), learner, topic, mistakes);
    }

    /** Topics of the modules the student can open. */
    @Transactional(readOnly = true)
    public List<TopicOption> topics(Long studentId, Long courseId) {
        LearnerState state = learnerStates.load(studentId, courseId);
        List<TopicOption> options = new ArrayList<>();
        for (Topic t : topics.findByCourse(courseId)) {
            CourseModule module = state.moduleById(t.getModule().getId()).orElse(null);
            if (module != null && state.isUnlocked(module)) {
                options.add(new TopicOption(t.getId(), t.getName(), module.getPosition(), module.getTitle()));
            }
        }
        return options;
    }

    private TopicMaterial topicMaterial(Long studentId, Long courseId, Long topicId) {
        LearnerState state = learnerStates.load(studentId, courseId);
        Topic topic = topics.findWithModule(topicId)
                .filter(t -> t.getModule().getCourse().getId().equals(courseId))
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "Topic not found in this course."));
        CourseModule module = state.moduleById(topic.getModule().getId()).orElseThrow();
        if (!state.isUnlocked(module)) {
            throw ApiException.forbidden(ErrorCodes.MODULE_LOCKED, "That topic's module is not unlocked yet.");
        }

        List<LessonExcerpt> lessons = new ArrayList<>();
        state.personalizationOf(module)
                .filter(p -> p.getStatus() == PersonalizationStatus.READY && p.getContent() != null)
                .ifPresent(p -> lessons.add(new LessonExcerpt("Your personalised notes", "PERSONALISED", truncate(p.getContent()))));
        for (ModuleMaterial m : state.materialsOf(module)) {
            if (m.getContent() != null && !m.getContent().isBlank()) {
                lessons.add(new LessonExcerpt(m.getTitle(), "TEACHER MATERIAL", truncate(m.getContent())));
            }
        }

        // Retrieval practice only reuses questions the student has already answered,
        // so upcoming assessments are never spoiled.
        List<ReviewQuestion> review = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (AttemptAnswer a : attemptAnswers.findByEnrollment(state.enrollment().getId())) {
            Question q = a.getQuestion();
            if (q.isCode() || !q.getTopic().getId().equals(topicId) || !seen.add(q.getId())) {
                continue;
            }
            List<AnswerOption> options = new ArrayList<>(q.getOptions());
            options.sort(Comparator.comparingInt(AnswerOption::getPosition));
            String correct = q.correctOption().map(AnswerOption::getLabel).orElse("");
            review.add(new ReviewQuestion(q.getPrompt(), options.stream().map(AnswerOption::getLabel).toList(), correct, q.getExplanation()));
            if (review.size() >= MAX_REVIEW_QUESTIONS) {
                break;
            }
        }
        return new TopicMaterial(topic.getId(), topic.getName(), module.getTitle(), lessons, review);
    }

    static String truncate(String text) {
        return text.length() <= MAX_MATERIAL_CHARS ? text : text.substring(0, MAX_MATERIAL_CHARS) + "\n[...]";
    }
}
