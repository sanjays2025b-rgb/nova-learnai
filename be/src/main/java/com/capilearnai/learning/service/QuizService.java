package com.capilearnai.learning.service;

import com.capilearnai.course.AnswerOption;
import com.capilearnai.course.CourseModule;
import com.capilearnai.course.Question;
import com.capilearnai.course.QuestionRepository;
import com.capilearnai.course.Quiz;
import com.capilearnai.course.QuizRepository;
import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.learning.domain.AdaptiveClassifier;
import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.QuizGrader;
import com.capilearnai.learning.domain.QuizGrader.GradableQuestion;
import com.capilearnai.learning.domain.QuizGrader.GradeResult;
import com.capilearnai.learning.domain.QuizGrader.GradedAnswer;
import com.capilearnai.learning.domain.QuizGrader.Response;
import com.capilearnai.learning.persistence.AttemptAnswer;
import com.capilearnai.learning.persistence.AttemptAnswerRepository;
import com.capilearnai.learning.persistence.Enrollment;
import com.capilearnai.learning.persistence.EnrollmentRepository;
import com.capilearnai.learning.persistence.QuizAttempt;
import com.capilearnai.learning.persistence.QuizAttemptRepository;
import com.capilearnai.learning.persistence.TierHistory;
import com.capilearnai.learning.persistence.TierHistoryRepository;
import com.capilearnai.learning.web.dto.LearningDtos.AnswerSelection;
import com.capilearnai.learning.web.dto.LearningDtos.AttemptHistoryItem;
import com.capilearnai.learning.web.dto.LearningDtos.AttemptResult;
import com.capilearnai.learning.web.dto.LearningDtos.Classification;
import com.capilearnai.learning.web.dto.LearningDtos.CodeTest;
import com.capilearnai.learning.web.dto.LearningDtos.Option;
import com.capilearnai.learning.web.dto.LearningDtos.QuizQuestion;
import com.capilearnai.learning.web.dto.LearningDtos.QuizView;
import com.capilearnai.learning.web.dto.LearningDtos.ReviewItem;
import com.capilearnai.learning.web.dto.LearningDtos.SubmitQuizRequest;
import com.capilearnai.user.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Quiz delivery, submission, grading and re-classification.
 *
 * Duplicate submissions are prevented at three levels:
 * 1. the student's enrollment row is locked for the duration of a submission,
 *    so concurrent submissions from the same student are serialised;
 * 2. an explicit existence check returns 409 QUIZ_ALREADY_SUBMITTED;
 * 3. the unique key (student_id, quiz_id) on quiz_attempts is the final guard.
 */
@Service
public class QuizService {

    private static final Logger log = LoggerFactory.getLogger(QuizService.class);

    private final QuizRepository quizzes;
    private final QuestionRepository questions;
    private final EnrollmentRepository enrollments;
    private final QuizAttemptRepository attempts;
    private final AttemptAnswerRepository attemptAnswers;
    private final TierHistoryRepository tierHistory;
    private final LearnerStateService learnerStates;
    private final NextModulePreparer nextModule;
    private final QuizGrader grader = new QuizGrader();
    private final AdaptiveClassifier classifier = new AdaptiveClassifier();

    public QuizService(QuizRepository quizzes, QuestionRepository questions, EnrollmentRepository enrollments,
                       QuizAttemptRepository attempts, AttemptAnswerRepository attemptAnswers,
                       TierHistoryRepository tierHistory, LearnerStateService learnerStates,
                       NextModulePreparer nextModule) {
        this.nextModule = nextModule;
        this.quizzes = quizzes;
        this.questions = questions;
        this.enrollments = enrollments;
        this.attempts = attempts;
        this.attemptAnswers = attemptAnswers;
        this.tierHistory = tierHistory;
        this.learnerStates = learnerStates;
    }

    /** Returns a quiz for taking. Correct answers are never included. */
    @Transactional(readOnly = true)
    public QuizView getQuiz(Long studentId, Long quizId) {
        Quiz quiz = findQuiz(quizId);
        CourseModule module = quiz.getModule();
        LearnerState state = learnerStates.load(studentId, module.getCourse().getId());
        requireVisible(state, quiz);

        QuizAttempt existing = state.attemptFor(quiz).orElse(null);
        if (existing != null) {
            return view(quiz, true, existing.getId(), List.of());
        }
        requireAccess(state, quiz);

        List<QuizQuestion> items = new ArrayList<>();
        for (Question q : orderedQuestions(quizId)) {
            List<Option> options = q.getOptions().stream()
                    .sorted(Comparator.comparingInt(AnswerOption::getPosition))
                    .map(o -> new Option(o.getId(), o.getLabel()))
                    .toList();
            items.add(new QuizQuestion(q.getId(), q.getPosition(), q.getPrompt(), q.getDifficulty(), q.getTopic().getName(), options,
                    q.getKind(), q.isCode() ? q.getStarterCode() : null, q.isCode() ? tests(q) : null));
        }
        return view(quiz, false, null, items);
    }

    @Transactional
    public AttemptResult submit(Long studentId, Long quizId, SubmitQuizRequest request) {
        Quiz quiz = findQuiz(quizId);
        Long courseId = quiz.getModule().getCourse().getId();

        Enrollment enrollment = enrollments.findForUpdate(studentId, courseId)
                .orElseThrow(() -> ApiException.forbidden(ErrorCodes.NOT_ENROLLED, "You are not enrolled in this course."));
        if (attempts.existsByStudentIdAndQuizId(studentId, quizId)) {
            throw ApiException.conflict(ErrorCodes.QUIZ_ALREADY_SUBMITTED, "You have already submitted this quiz.");
        }
        LearnerState state = learnerStates.build(enrollment);
        requireVisible(state, quiz);
        requireAccess(state, quiz);

        Map<Long, Response> answers = toAnswerMap(request);
        List<Question> quizQuestions = orderedQuestions(quizId);
        Map<Long, Question> questionById = new HashMap<>();
        Map<Long, AnswerOption> optionById = new HashMap<>();
        List<GradableQuestion> gradable = new ArrayList<>();
        for (Question q : quizQuestions) {
            questionById.put(q.getId(), q);
            if (q.isCode()) {
                gradable.add(GradableQuestion.code(q.getId(), q.getTopic().getId(), q.getTests().size()));
                continue;
            }
            Set<Long> optionIds = new HashSet<>();
            for (AnswerOption o : q.getOptions()) {
                optionIds.add(o.getId());
                optionById.put(o.getId(), o);
            }
            AnswerOption correct = q.correctOption().orElseThrow(() ->
                    new IllegalStateException("Question " + q.getId() + " has no correct option configured"));
            gradable.add(new GradableQuestion(q.getId(), q.getTopic().getId(), optionIds, correct.getId()));
        }

        GradeResult result = grader.gradeResponses(gradable, answers);

        Instant now = Instant.now();
        User student = enrollment.getStudent();
        QuizAttempt attempt = new QuizAttempt(enrollment, student, quiz, result.correctCount(), result.totalCount(), result.percent(), now);
        for (GradedAnswer graded : result.answers()) {
            Question q = questionById.get(graded.questionId());
            attempt.addAnswer(q.isCode()
                    ? AttemptAnswer.code(q, graded.code(), graded.testsPassed(), graded.testsTotal(), graded.correct())
                    : new AttemptAnswer(q, optionById.get(graded.selectedOptionId()), graded.correct()));
        }
        attempts.saveAndFlush(attempt);

        long correct = state.correctAnswers() + result.correctCount();
        long total = state.answeredQuestions() + result.totalCount();
        int baseline = state.baselineSubmitted() + (quiz.getKind() == com.capilearnai.learning.domain.QuizKind.BASELINE ? 1 : 0);
        BigDecimal cumulative = AdaptiveClassifier.percent(correct, total);

        LearnerTier previous = enrollment.getTier();
        LearnerTier next = classifier.classify(correct, total, state.baselineCompleteWith(quiz.getId()));
        boolean changed = enrollment.applyTier(next, now);
        if (changed) {
            tierHistory.save(new TierHistory(enrollment, next, cumulative, attempt, now));
            log.info("Student {} reclassified {} -> {} in course {} at {}% after quiz {}",
                    studentId, previous, next, courseId, cumulative, quizId);
        }

        nextModule.prepareAfterCommit(enrollment.getId());

        Classification classification = new Classification(previous, next, changed, cumulative, correct, total,
                baseline, state.baselineRequired());
        return toResult(attempt, review(quizQuestions, attempt.getAnswers()), classification);
    }

    /** Result of one of the student's own attempts. Other students' attempts return 404. */
    @Transactional(readOnly = true)
    public AttemptResult getAttempt(Long studentId, Long attemptId) {
        QuizAttempt attempt = attempts.findOwned(attemptId, studentId)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "Attempt not found."));
        List<AttemptAnswer> answers = attemptAnswers.findByAttempt(attemptId);
        List<Long> questionIds = answers.stream().map(a -> a.getQuestion().getId()).toList();
        List<Question> withOptions = questionIds.isEmpty() ? List.of() : questions.findByIdsWithOptions(questionIds);
        withOptions = new ArrayList<>(withOptions);
        withOptions.sort(Comparator.comparingInt(Question::getPosition));

        LearnerState state = learnerStates.build(attempt.getEnrollment());
        Classification classification = new Classification(state.tier(), state.tier(), false, state.cumulativePercent(),
                state.correctAnswers(), state.answeredQuestions(), state.baselineSubmitted(),
                state.baselineRequired());
        return toResult(attempt, review(withOptions, answers), classification);
    }

    @Transactional(readOnly = true)
    public List<AttemptHistoryItem> history(Long studentId, Long courseId) {
        LearnerState state = learnerStates.load(studentId, courseId);
        List<AttemptHistoryItem> items = new ArrayList<>();
        List<QuizAttempt> ordered = new ArrayList<>(state.attempts());
        ordered.sort(Comparator.comparing(QuizAttempt::getSubmittedAt).reversed());
        for (QuizAttempt a : ordered) {
            items.add(new AttemptHistoryItem(a.getId(), a.getQuiz().getId(), a.getQuiz().getTitle(), a.getQuiz().getKind(),
                    a.getQuiz().getModule().getPosition(), a.getQuiz().getModule().getTitle(), a.getCorrectCount(),
                    a.getTotalCount(), a.getScorePercent(), a.getSubmittedAt().toString()));
        }
        return items;
    }

    // ---------------------------------------------------------------- helpers

    private Quiz findQuiz(Long quizId) {
        return quizzes.findWithCourse(quizId)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "Quiz not found."));
    }

    /**
     * Drafts and other students' special quizzes are reported as missing, so their existence is never revealed.
     */
    static void requireVisible(LearnerState state, Quiz quiz) {
        boolean ownSpecial = quiz.getEnrollment() == null || quiz.getEnrollment().getId().equals(state.enrollment().getId());
        if (!quiz.isPublished() || !ownSpecial) {
            throw ApiException.notFound(ErrorCodes.NOT_FOUND, "Quiz not found.");
        }
    }

    private static void requireAccess(LearnerState state, Quiz quiz) {
        if (!state.isUnlocked(quiz.getModule())) {
            throw ApiException.forbidden(ErrorCodes.MODULE_LOCKED, "This quiz's module is locked.");
        }
        if (!state.canAccess(quiz)) {
            throw ApiException.forbidden(ErrorCodes.QUIZ_NOT_AVAILABLE, "This quiz is not available to you.");
        }
    }

    private List<Question> orderedQuestions(Long quizId) {
        List<Question> list = new ArrayList<>(questions.findByQuizWithOptions(quizId));
        list.sort(Comparator.comparingInt(Question::getPosition));
        return list;
    }

    static Map<Long, Response> toAnswerMap(SubmitQuizRequest request) {
        Map<Long, Response> answers = new LinkedHashMap<>();
        for (AnswerSelection selection : request.answers()) {
            Response response = new Response(selection.optionId(), selection.code(), selection.testsPassed(), selection.testsTotal());
            if (answers.put(selection.questionId(), response) != null) {
                throw ApiException.badRequest(ErrorCodes.INVALID_SUBMISSION,
                        "Question " + selection.questionId() + " was answered more than once.");
            }
        }
        return answers;
    }

    private static QuizView view(Quiz quiz, boolean submitted, Long attemptId, List<QuizQuestion> items) {
        CourseModule m = quiz.getModule();
        return new QuizView(quiz.getId(), m.getCourse().getId(), m.getId(), m.getPosition(), m.getTitle(), quiz.getTitle(),
                quiz.getKind(), submitted, attemptId, items);
    }

    private static List<ReviewItem> review(List<Question> orderedQuestions, List<AttemptAnswer> answers) {
        Map<Long, AttemptAnswer> byQuestion = new HashMap<>();
        for (AttemptAnswer a : answers) {
            byQuestion.put(a.getQuestion().getId(), a);
        }
        List<ReviewItem> items = new ArrayList<>();
        for (Question q : orderedQuestions) {
            AttemptAnswer a = byQuestion.get(q.getId());
            if (a == null) {
                continue;
            }
            List<Option> options = q.getOptions().stream()
                    .sorted(Comparator.comparingInt(AnswerOption::getPosition))
                    .map(o -> new Option(o.getId(), o.getLabel()))
                    .toList();
            Long correctId = q.correctOption().map(AnswerOption::getId).orElse(null);
            items.add(new ReviewItem(q.getId(), q.getPosition(), q.getPrompt(), q.getTopic().getName(), options,
                    a.getSelectedOption() == null ? null : a.getSelectedOption().getId(), correctId, a.isCorrect(),
                    q.getExplanation(), q.getKind(), a.getCode(), a.getTestsPassed(), a.getTestsTotal(),
                    q.isCode() ? tests(q) : null));
        }
        return items;
    }

    private static List<CodeTest> tests(Question q) {
        return q.getTests().stream().map(t -> new CodeTest(t.getLabel(), t.getCode())).toList();
    }

    private static AttemptResult toResult(QuizAttempt attempt, List<ReviewItem> review, Classification classification) {
        Quiz quiz = attempt.getQuiz();
        CourseModule m = quiz.getModule();
        return new AttemptResult(attempt.getId(), quiz.getId(), quiz.getTitle(), quiz.getKind(), m.getCourse().getId(),
                m.getPosition(), m.getTitle(), attempt.getCorrectCount(), attempt.getTotalCount(), attempt.getScorePercent(),
                attempt.getSubmittedAt().toString(), review, classification);
    }
}
