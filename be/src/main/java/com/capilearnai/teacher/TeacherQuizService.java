package com.capilearnai.teacher;

import com.capilearnai.ai.MaterialDigestService;
import com.capilearnai.ai.QuizDraftJob;
import com.capilearnai.ai.llm.LlmClient;
import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.course.AnswerOption;
import com.capilearnai.course.CourseModule;
import com.capilearnai.course.ModuleMaterialRepository;
import com.capilearnai.course.Question;
import com.capilearnai.course.QuestionRepository;
import com.capilearnai.course.Quiz;
import com.capilearnai.course.QuizRepository;
import com.capilearnai.course.TopicResolver;
import com.capilearnai.learning.domain.GenerationState;
import com.capilearnai.learning.domain.QuizKind;
import com.capilearnai.learning.domain.QuizOrigin;
import com.capilearnai.learning.persistence.QuizAttemptRepository;
import com.capilearnai.teacher.TeacherDtos.CreateQuizRequest;
import com.capilearnai.teacher.TeacherDtos.GenerateQuizRequest;
import com.capilearnai.teacher.TeacherDtos.ModuleDetail;
import com.capilearnai.teacher.TeacherDtos.QuestionInput;
import com.capilearnai.teacher.TeacherDtos.QuestionView;
import com.capilearnai.teacher.TeacherDtos.TestInput;
import com.capilearnai.teacher.TeacherDtos.QuizEditor;
import com.capilearnai.teacher.TeacherDtos.QuizSummary;
import com.capilearnai.teacher.TeacherDtos.UpdateQuizRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Teacher quizzes: AI-drafted or hand-written, reviewed and edited by the teacher, then published.
 * Module 1 quizzes are BASELINE (they classify students); modules 2-5 have CHECKPOINT quizzes.
 * Once any student has submitted a quiz it is locked: editing it would change past scores.
 */
@Service
public class TeacherQuizService {

    private final QuizRepository quizzes;
    private final QuestionRepository questions;
    private final QuizAttemptRepository attempts;
    private final ModuleMaterialRepository materials;
    private final TopicResolver topics;
    private final MaterialDigestService digests;
    private final QuizDraftJob draftJob;
    private final LlmClient llm;
    private final TeacherAccess access;

    public TeacherQuizService(QuizRepository quizzes, QuestionRepository questions, QuizAttemptRepository attempts,
                              ModuleMaterialRepository materials, TopicResolver topics, MaterialDigestService digests,
                              QuizDraftJob draftJob, LlmClient llm, TeacherAccess access) {
        this.quizzes = quizzes;
        this.questions = questions;
        this.attempts = attempts;
        this.materials = materials;
        this.topics = topics;
        this.digests = digests;
        this.draftJob = draftJob;
        this.llm = llm;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public ModuleDetail module(Long teacherId, Long moduleId) {
        CourseModule module = access.module(teacherId, moduleId);
        List<TeacherDtos.Material> mats = materials.findByModule(moduleId).stream().map(MaterialService::toDto).toList();
        Map<Long, Long> counts = questionCounts(module.getCourse().getId());
        List<QuizSummary> list = new ArrayList<>();
        for (Quiz q : quizzes.findTeacherQuizzesByCourse(module.getCourse().getId(), QuizKind.SPECIAL)) {
            if (q.getModule().getId().equals(moduleId)) {
                list.add(summary(q, counts.getOrDefault(q.getId(), 0L), attempts.countByQuiz(q.getId())));
            }
        }
        LlmClient.Status ai = llm.status();
        int readable = mats.stream().mapToInt(TeacherDtos.Material::textChars).sum();
        return new ModuleDetail(module.getId(), module.getCourse().getId(), module.getCourse().getTitle(),
                module.getCourse().getSubjectCode(), module.getPosition(), module.getTitle(), module.getSummary(),
                kindFor(module), mats, list, readable, ai.available(), ai.detail());
    }

    @Transactional
    public QuizEditor create(Long teacherId, Long moduleId, CreateQuizRequest request) {
        CourseModule module = access.module(teacherId, moduleId);
        String title = request == null || request.title() == null || request.title().isBlank()
                ? defaultTitle(module) : request.title().trim();
        Quiz quiz = quizzes.saveAndFlush(Quiz.teacherDraft(module, kindFor(module), title, QuizOrigin.TEACHER,
                quizzes.maxTeacherPosition(moduleId) + 1));
        return editor(teacherId, quiz.getId());
    }

    /** Creates a draft and asks the AI to fill it from the module's material, in the background. */
    @Transactional
    public QuizEditor generate(Long teacherId, Long moduleId, GenerateQuizRequest request) {
        CourseModule module = access.module(teacherId, moduleId);
        if (digests.forModule(moduleId).isEmpty()) {
            throw ApiException.badRequest(ErrorCodes.NO_MATERIAL,
                    "Add notes or upload a file with readable text to this module before generating questions.");
        }
        LlmClient.Status ai = llm.status();
        if (!ai.available()) {
            throw ApiException.serviceUnavailable(ErrorCodes.AI_UNAVAILABLE, "The AI model isn't available: " + ai.detail());
        }
        String title = request.title() == null || request.title().isBlank() ? defaultTitle(module) : request.title().trim();
        Quiz quiz = Quiz.teacherDraft(module, kindFor(module), title, QuizOrigin.AI, quizzes.maxTeacherPosition(moduleId) + 1);
        quiz.startGeneration();
        quiz = quizzes.saveAndFlush(quiz);
        draftJob.scheduleAfterCommit(quiz.getId(), request.questionCount(), request.instructions());
        return editor(teacherId, quiz.getId());
    }

    @Transactional(readOnly = true)
    public QuizEditor editor(Long teacherId, Long quizId) {
        Quiz quiz = access.teacherQuiz(teacherId, quizId);
        List<Question> list = new ArrayList<>(questions.findByQuizWithOptions(quizId));
        list.sort(Comparator.comparingInt(Question::getPosition));
        List<QuestionView> views = new ArrayList<>();
        for (Question q : list) {
            if (q.isCode()) {
                List<TestInput> tests = q.getTests().stream().map(t -> new TestInput(t.getLabel(), t.getCode())).toList();
                views.add(new QuestionView(q.getId(), q.getTopic().getName(), q.getPrompt(), List.of(), 0, q.getExplanation(),
                        q.getDifficulty(), q.getKind(), q.getStarterCode(), tests));
                continue;
            }
            List<AnswerOption> options = new ArrayList<>(q.getOptions());
            options.sort(Comparator.comparingInt(AnswerOption::getPosition));
            int correct = 0;
            List<String> labels = new ArrayList<>();
            for (int i = 0; i < options.size(); i++) {
                labels.add(options.get(i).getLabel());
                if (options.get(i).isCorrect()) {
                    correct = i;
                }
            }
            views.add(new QuestionView(q.getId(), q.getTopic().getName(), q.getPrompt(), labels, correct, q.getExplanation(),
                    q.getDifficulty(), q.getKind(), null, null));
        }
        long attemptCount = attempts.countByQuiz(quizId);
        CourseModule m = quiz.getModule();
        return new QuizEditor(quiz.getId(), m.getCourse().getId(), m.getCourse().getTitle(), m.getId(), m.getPosition(),
                m.getTitle(), quiz.getTitle(), quiz.getKind(), quiz.getStatus(), quiz.getOrigin(), quiz.getGeneration(),
                quiz.getGenerationError(), attemptCount, attemptCount > 0, views);
    }

    /** Replaces the quiz's title and questions. Not allowed once students have submitted it. */
    @Transactional
    public QuizEditor update(Long teacherId, Long quizId, UpdateQuizRequest request) {
        Quiz quiz = access.teacherQuiz(teacherId, quizId);
        requireEditable(quiz);
        List<String> problems = new ArrayList<>();
        for (int i = 0; i < request.questions().size(); i++) {
            validateQuestion(i + 1, request.questions().get(i), problems);
        }
        if (!problems.isEmpty()) {
            throw ApiException.badRequest(ErrorCodes.QUIZ_INVALID, String.join(" ", problems));
        }
        if (quiz.isPublished() && request.questions().isEmpty()) {
            throw ApiException.badRequest(ErrorCodes.QUIZ_INVALID, "A published quiz needs at least one question. Unpublish it first.");
        }
        TopicResolver.Session session = topics.session(quiz.getModule());
        List<Question> built = new ArrayList<>();
        for (QuestionInput in : request.questions()) {
            if (in.isCode()) {
                List<Question.TestCase> cases = in.tests().stream()
                        .map(t -> new Question.TestCase(t.label().strip(), stripTrailing(t.code()))).toList();
                built.add(Question.code(session.resolve(in.topic()), in.prompt().strip(),
                        in.explanation() == null || in.explanation().isBlank() ? "Your code needs to pass every test." : in.explanation().strip(),
                        in.difficulty(), in.starterCode() == null ? "" : stripTrailing(in.starterCode()), cases));
                continue;
            }
            List<String> options = in.options().stream().map(String::strip).toList();
            built.add(new Question(session.resolve(in.topic()), in.prompt().strip(),
                    in.explanation() == null || in.explanation().isBlank() ? "The correct answer is: " + options.get(in.correctIndex())
                            : in.explanation().strip(),
                    in.difficulty(), options, in.correctIndex()));
        }
        quiz.rename(request.title().trim());
        quiz.replaceQuestions(built);
        if (quiz.getGeneration() == GenerationState.FAILED) {
            quiz.generationSucceeded();
        }
        quizzes.flush();
        return editor(teacherId, quizId);
    }

    @Transactional
    public QuizEditor publish(Long teacherId, Long quizId) {
        Quiz quiz = access.teacherQuiz(teacherId, quizId);
        if (quiz.getGeneration() == GenerationState.GENERATING) {
            throw ApiException.conflict(ErrorCodes.GENERATION_IN_PROGRESS, "The AI is still writing this quiz.");
        }
        if (questions.findByQuizWithOptions(quizId).isEmpty()) {
            throw ApiException.badRequest(ErrorCodes.QUIZ_INVALID, "Add at least one question before publishing.");
        }
        quiz.publish();
        quizzes.flush();
        return editor(teacherId, quizId);
    }

    @Transactional
    public QuizEditor unpublish(Long teacherId, Long quizId) {
        Quiz quiz = access.teacherQuiz(teacherId, quizId);
        if (attempts.existsByQuizId(quizId)) {
            throw ApiException.conflict(ErrorCodes.QUIZ_LOCKED, "Students have already submitted this quiz, so it stays published.");
        }
        quiz.unpublish();
        quizzes.flush();
        return editor(teacherId, quizId);
    }

    @Transactional
    public void delete(Long teacherId, Long quizId) {
        Quiz quiz = access.teacherQuiz(teacherId, quizId);
        if (attempts.existsByQuizId(quizId)) {
            throw ApiException.conflict(ErrorCodes.QUIZ_LOCKED, "Students have already submitted this quiz, so it can't be deleted.");
        }
        quizzes.delete(quiz);
    }

    private void requireEditable(Quiz quiz) {
        if (quiz.getGeneration() == GenerationState.GENERATING) {
            throw ApiException.conflict(ErrorCodes.GENERATION_IN_PROGRESS, "The AI is still writing this quiz. Try again in a moment.");
        }
        if (attempts.existsByQuizId(quiz.getId())) {
            throw ApiException.conflict(ErrorCodes.QUIZ_LOCKED, "Students have already submitted this quiz, so it can't be changed.");
        }
    }

    static void validateQuestion(int number, QuestionInput in, List<String> problems) {
        if (in.isCode()) {
            if (in.tests() == null || in.tests().isEmpty()) {
                problems.add("Question " + number + " is a coding question and needs at least one test.");
            }
            return;
        }
        if (in.options() == null || in.options().size() < 2) {
            problems.add("Question " + number + " needs 2 to 6 options.");
            return;
        }
        if (in.correctIndex() == null) {
            problems.add("Question " + number + " must mark one of its options as correct.");
            return;
        }
        Set<String> seen = new HashSet<>();
        for (String option : in.options()) {
            if (!seen.add(option.strip().toLowerCase(Locale.ROOT))) {
                problems.add("Question " + number + " has duplicate options.");
                break;
            }
        }
        if (in.correctIndex() >= in.options().size()) {
            problems.add("Question " + number + " must mark one of its options as correct.");
        }
    }

    /** Keeps indentation (it matters in Python) but drops trailing blank space. */
    static String stripTrailing(String code) {
        return code.replace("\r\n", "\n").stripTrailing();
    }

    static QuizKind kindFor(CourseModule module) {
        return module.getPosition() == 1 ? QuizKind.BASELINE : QuizKind.CHECKPOINT;
    }

    static String defaultTitle(CourseModule module) {
        return module.getPosition() == 1 ? "Module 1 quiz" : "Module " + module.getPosition() + " checkpoint";
    }

    static QuizSummary summary(Quiz q, long questionCount, long attemptCount) {
        return new QuizSummary(q.getId(), q.getTitle(), q.getKind(), q.getStatus(), q.getOrigin(), q.getGeneration(),
                q.getGenerationError(), questionCount, attemptCount, q.getCreatedAt().toString(),
                q.getPublishedAt() == null ? null : q.getPublishedAt().toString());
    }

    private Map<Long, Long> questionCounts(Long courseId) {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : quizzes.countQuestionsByQuiz(courseId)) {
            counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return counts;
    }
}
