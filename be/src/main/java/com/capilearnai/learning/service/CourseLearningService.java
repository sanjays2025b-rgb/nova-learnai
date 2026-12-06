package com.capilearnai.learning.service;

import com.capilearnai.ai.MaterialDigestService;
import com.capilearnai.ai.llm.LlmClient;
import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.course.Course;
import com.capilearnai.course.CourseModule;
import com.capilearnai.course.CourseRepository;
import com.capilearnai.course.ModuleMaterial;
import com.capilearnai.course.ModuleMaterialRepository;
import com.capilearnai.course.Quiz;
import com.capilearnai.course.QuizRepository;
import com.capilearnai.learning.domain.AdaptiveClassifier;
import com.capilearnai.learning.domain.ModuleProgressPolicy.ModuleState;
import com.capilearnai.learning.domain.ModuleProgressPolicy.ModuleStatus;
import com.capilearnai.learning.persistence.Enrollment;
import com.capilearnai.learning.persistence.EnrollmentRepository;
import com.capilearnai.learning.persistence.PersonalizedModule;
import com.capilearnai.learning.persistence.QuizAttempt;
import com.capilearnai.learning.web.dto.LearningDtos.CourseOption;
import com.capilearnai.learning.web.dto.LearningDtos.CourseOverview;
import com.capilearnai.learning.web.dto.LearningDtos.EnrolledCourse;
import com.capilearnai.learning.web.dto.LearningDtos.JoinRequest;
import com.capilearnai.learning.web.dto.LearningDtos.ModuleDetail;
import com.capilearnai.learning.web.dto.LearningDtos.ModuleSummary;
import com.capilearnai.learning.web.dto.LearningDtos.PerformanceSummary;
import com.capilearnai.learning.web.dto.LearningDtos.Personalization;
import com.capilearnai.learning.web.dto.LearningDtos.Progress;
import com.capilearnai.learning.web.dto.LearningDtos.QuizCard;
import com.capilearnai.learning.web.dto.LearningDtos.StudentMaterial;
import com.capilearnai.learning.web.dto.LearningDtos.TeacherCourses;
import com.capilearnai.teacher.MaterialService;
import com.capilearnai.teacher.MaterialService.Download;
import com.capilearnai.user.Role;
import com.capilearnai.user.User;
import com.capilearnai.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Set;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The student's view of their courses: joining, course overview, module pages and material downloads. */
@Service
public class CourseLearningService {

    private final CourseRepository courses;
    private final QuizRepository quizzes;
    private final ModuleMaterialRepository materials;
    private final EnrollmentRepository enrollments;
    private final UserRepository users;
    private final LearnerStateService learnerStates;
    private final PersonalizationService personalization;
    private final MaterialDigestService digests;
    private final MaterialService materialService;
    private final LlmClient llm;

    public CourseLearningService(CourseRepository courses, QuizRepository quizzes, ModuleMaterialRepository materials,
                                 EnrollmentRepository enrollments, UserRepository users, LearnerStateService learnerStates,
                                 PersonalizationService personalization, MaterialDigestService digests,
                                 MaterialService materialService, LlmClient llm) {
        this.courses = courses;
        this.quizzes = quizzes;
        this.materials = materials;
        this.enrollments = enrollments;
        this.users = users;
        this.learnerStates = learnerStates;
        this.personalization = personalization;
        this.digests = digests;
        this.materialService = materialService;
        this.llm = llm;
    }

    @Transactional(readOnly = true)
    public List<EnrolledCourse> myCourses(Long studentId) {
        List<EnrolledCourse> result = new ArrayList<>();
        for (Enrollment e : enrollments.findByStudent(studentId)) {
            result.add(toEnrolled(e));
        }
        return result;
    }

    /** Lists a teacher's open courses so the student can pick one instead of typing the subject code. */
    @Transactional(readOnly = true)
    public TeacherCourses teacherCourses(Long studentId, String rawTeacherCode) {
        String teacherCode = rawTeacherCode == null ? "" : rawTeacherCode.trim().toUpperCase(Locale.ROOT);
        User teacher = users.findByTeacherCode(teacherCode)
                .filter(u -> u.getRole() == Role.TEACHER)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.TEACHER_NOT_FOUND,
                        "No teacher has the code " + teacherCode + ". Check it with your teacher."));
        Set<Long> joined = new HashSet<>();
        for (Enrollment e : enrollments.findByStudent(studentId)) {
            joined.add(e.getCourse().getId());
        }
        List<CourseOption> options = courses.findPublishedByTeacher(teacher.getId()).stream()
                .map(c -> new CourseOption(c.getId(), c.getSubjectCode(), c.getTitle(), c.getDescription(), joined.contains(c.getId())))
                .toList();
        return new TeacherCourses(teacher.getTeacherCode(), teacher.getFullName(), options);
    }

    /**
     * Joins a published course using the teacher's code and the course's subject code.
     * Joining the same course twice is rejected.
     */
    @Transactional
    public EnrolledCourse join(Long studentId, JoinRequest request) {
        String teacherCode = request.teacherCode().trim().toUpperCase(Locale.ROOT);
        String subjectCode = request.subjectCode().trim().toUpperCase(Locale.ROOT);
        Course course = courses.findByCodes(teacherCode, subjectCode)
                .filter(Course::isPublished)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.COURSE_NOT_FOUND,
                        "No open course matches that teacher code and subject code. Check both codes with your teacher."));
        if (enrollments.findByStudentAndCourse(studentId, course.getId()).isPresent()) {
            throw ApiException.conflict(ErrorCodes.ALREADY_ENROLLED, "You have already joined " + course.getTitle() + ".");
        }
        User student = users.findById(studentId)
                .filter(u -> u.getRole() == Role.STUDENT)
                .orElseThrow(() -> ApiException.unauthorized(ErrorCodes.UNAUTHORIZED, "Your account no longer exists."));
        // The unique key (student, course) rejects a concurrent duplicate join; the handler answers 409.
        Enrollment enrollment = enrollments.saveAndFlush(new Enrollment(student, course));
        return toEnrolled(enrollment);
    }

    @Transactional(readOnly = true)
    public CourseOverview overview(Long studentId, Long courseId) {
        LearnerState state = learnerStates.load(studentId, courseId);
        List<ModuleSummary> summaries = new ArrayList<>();
        int modulesCompleted = 0;
        int quizzesAssigned = 0;
        int quizzesSubmitted = 0;
        for (CourseModule module : state.modules()) {
            ModuleState ms = state.stateOf(module);
            summaries.add(new ModuleSummary(module.getId(), module.getPosition(), module.getTitle(), module.getSummary(),
                    ms.status(), ms.assignedQuizzes(), ms.submittedAssignedQuizzes(), state.materialsOf(module).size(),
                    state.personalizationOf(module).map(PersonalizedModule::getStatus).orElse(null),
                    moduleAverage(state, module)));
            if (ms.status() == ModuleStatus.COMPLETED) {
                modulesCompleted++;
            }
            if (ms.unlocked()) {
                quizzesAssigned += ms.assignedQuizzes();
                quizzesSubmitted += ms.submittedAssignedQuizzes();
            }
        }
        BigDecimal percentComplete = AdaptiveClassifier.percent(modulesCompleted, state.modules().size());
        Progress progress = new Progress(modulesCompleted, state.modules().size(), quizzesSubmitted, quizzesAssigned, percentComplete);
        Enrollment e = state.enrollment();
        return new CourseOverview(toEnrolled(e), e.getTier(),
                e.getClassifiedAt() == null ? null : e.getClassifiedAt().toString(),
                performance(state), progress,
                state.currentModule().map(CourseModule::getPosition).orElse(null), summaries);
    }

    /**
     * A module page. For modules 2-5 this also makes sure the student's personalised notes exist and
     * match their current level (queuing AI generation when needed), which is why it is read-write.
     */
    @Transactional
    public ModuleDetail module(Long studentId, Long courseId, int position) {
        LearnerState state = learnerStates.load(studentId, courseId);
        CourseModule module = requireOpenModule(state, position);
        PersonalizedModule p = personalization.ensureFresh(state, module).orElse(null);
        return moduleDetail(state, module, p);
    }

    /** Student-requested refresh of the personalised notes and special quiz. */
    @Transactional
    public ModuleDetail regenerate(Long studentId, Long courseId, int position) {
        LearnerState state = learnerStates.load(studentId, courseId);
        CourseModule module = requireOpenModule(state, position);
        PersonalizedModule p = personalization.regenerate(state, module);
        return moduleDetail(state, module, p);
    }

    /** A teacher file, downloadable by enrolled students once its module is open. */
    @Transactional(readOnly = true)
    public Download downloadMaterial(Long studentId, Long materialId) {
        ModuleMaterial material = materials.findWithCourse(materialId)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "Material not found."));
        LearnerState state = learnerStates.load(studentId, material.getModule().getCourse().getId());
        CourseModule module = state.moduleById(material.getModule().getId()).orElseThrow();
        if (!state.isUnlocked(module)) {
            throw ApiException.forbidden(ErrorCodes.MODULE_LOCKED, "This module is not unlocked yet.");
        }
        return materialService.download(material);
    }

    // ---------------------------------------------------------------- helpers

    private CourseModule requireOpenModule(LearnerState state, int position) {
        CourseModule module = state.moduleAt(position)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "Module " + position + " not found."));
        if (!state.isUnlocked(module)) {
            throw ApiException.forbidden(ErrorCodes.MODULE_LOCKED, lockedMessage(state, module));
        }
        return module;
    }

    private ModuleDetail moduleDetail(LearnerState state, CourseModule module, PersonalizedModule p) {
        Map<Long, Long> counts = questionCounts(state.enrollment().getCourse().getId());
        List<QuizCard> cards = new ArrayList<>();
        for (Quiz quiz : state.quizzesOf(module)) {
            QuizAttempt attempt = state.attemptFor(quiz).orElse(null);
            cards.add(new QuizCard(quiz.getId(), quiz.getTitle(), quiz.getKind(), counts.getOrDefault(quiz.getId(), 0L),
                    attempt != null, attempt == null ? null : attempt.getId(), attempt == null ? null : attempt.getScorePercent()));
        }
        List<StudentMaterial> mats = new ArrayList<>();
        for (ModuleMaterial m : state.materialsOf(module)) {
            mats.add(new StudentMaterial(m.getId(), m.getKind(), m.getTitle(), m.getContent(), m.getFileName(), m.getFileSize()));
        }
        String hash = PersonalizationService.isAdaptive(module) ? digests.forModule(module.getId()).hash() : null;
        Personalization dto = PersonalizationService.toDto(p, state.tier(), hash);
        return new ModuleDetail(module.getId(), state.enrollment().getCourse().getId(), module.getPosition(), module.getTitle(),
                module.getSummary(), state.stateOf(module).status(), state.tier(), mats, dto, cards, llm.status().available());
    }

    static PerformanceSummary performance(LearnerState state) {
        return new PerformanceSummary(state.correctAnswers(), state.answeredQuestions(), state.cumulativePercent(),
                state.quizzesSubmitted(), state.baselineSubmitted(), state.baselineRequired());
    }

    static EnrolledCourse toEnrolled(Enrollment e) {
        Course c = e.getCourse();
        return new EnrolledCourse(c.getId(), c.getSubjectCode(), c.getTitle(), c.getDescription(), c.getTeacher().getFullName(),
                c.getTeacher().getTeacherCode(), e.getTier(), e.getEnrolledAt().toString(), c.isPublished());
    }

    private Map<Long, Long> questionCounts(Long courseId) {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : quizzes.countQuestionsByQuiz(courseId)) {
            counts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        return counts;
    }

    private static BigDecimal moduleAverage(LearnerState state, CourseModule module) {
        long correct = 0;
        long total = 0;
        for (QuizAttempt a : state.attempts()) {
            if (a.getQuiz().getModule().getId().equals(module.getId())) {
                correct += a.getCorrectCount();
                total += a.getTotalCount();
            }
        }
        return total == 0 ? null : AdaptiveClassifier.percent(correct, total);
    }

    private static String lockedMessage(LearnerState state, CourseModule module) {
        if (state.tier() == com.capilearnai.learning.domain.LearnerTier.UNCLASSIFIED) {
            return "Complete the Module 1 quizzes to unlock your personalised learning path.";
        }
        return "Complete the assessments in Module " + (module.getPosition() - 1) + " to unlock Module " + module.getPosition() + ".";
    }
}
