package com.capilearnai.teacher;

import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.course.Course;
import com.capilearnai.course.CourseModule;
import com.capilearnai.course.Quiz;
import com.capilearnai.course.QuizRepository;
import com.capilearnai.learning.domain.AdaptiveClassifier;
import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.ModuleProgressPolicy.ModuleStatus;
import com.capilearnai.learning.domain.TopicAnalytics;
import com.capilearnai.learning.domain.TopicAnalytics.TopicStat;
import com.capilearnai.course.CourseRepository;
import com.capilearnai.learning.domain.QuizKind;
import com.capilearnai.learning.persistence.AttemptAnswer;
import com.capilearnai.learning.persistence.AttemptAnswerRepository;
import com.capilearnai.learning.persistence.Enrollment;
import com.capilearnai.learning.persistence.QuizAttemptRepository;
import com.capilearnai.learning.persistence.EnrollmentRepository;
import com.capilearnai.learning.persistence.PersonalizedModule;
import com.capilearnai.learning.persistence.QuizAttempt;
import com.capilearnai.learning.service.LearnerState;
import com.capilearnai.learning.service.LearnerStateService;
import com.capilearnai.learning.service.PerformanceService;
import com.capilearnai.teacher.GradebookCalculator.AnswerFactRow;
import com.capilearnai.teacher.GradebookCalculator.AttemptFact;
import com.capilearnai.teacher.GradebookCalculator.QuizFact;
import com.capilearnai.teacher.GradebookCalculator.StudentFact;
import com.capilearnai.teacher.TeacherDtos.CourseMarks;
import com.capilearnai.teacher.TeacherDtos.CourseStats;
import com.capilearnai.teacher.TeacherDtos.Gradebook;
import com.capilearnai.teacher.TeacherDtos.GradebookStats;
import com.capilearnai.teacher.TeacherDtos.MarksOverview;
import com.capilearnai.teacher.TeacherDtos.Roster;
import com.capilearnai.teacher.TeacherDtos.SpecialQuizInfo;
import com.capilearnai.teacher.TeacherDtos.StudentDetail;
import com.capilearnai.teacher.TeacherDtos.StudentModule;
import com.capilearnai.teacher.TeacherDtos.StudentRow;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Marks and progress of the students in a teacher's own course. */
@Service
public class TeacherInsightsService {

    private final TeacherAccess access;
    private final EnrollmentRepository enrollments;
    private final LearnerStateService learnerStates;
    private final PerformanceService performance;
    private final QuizRepository quizzes;
    private final CourseRepository courses;
    private final QuizAttemptRepository attempts;
    private final AttemptAnswerRepository answers;

    public TeacherInsightsService(TeacherAccess access, EnrollmentRepository enrollments, LearnerStateService learnerStates,
                                  PerformanceService performance, QuizRepository quizzes, CourseRepository courses,
                                  QuizAttemptRepository attempts, AttemptAnswerRepository answers) {
        this.access = access;
        this.enrollments = enrollments;
        this.learnerStates = learnerStates;
        this.performance = performance;
        this.quizzes = quizzes;
        this.courses = courses;
        this.attempts = attempts;
        this.answers = answers;
    }

    /** Every course of the teacher with its class summary. */
    @Transactional(readOnly = true)
    public MarksOverview overview(Long teacherId) {
        List<CourseMarks> list = new ArrayList<>();
        long students = 0;
        long correct = 0;
        long answered = 0;
        for (Course c : courses.findByTeacher(teacherId)) {
            Roster r = roster(teacherId, c.getId());
            String last = r.students().stream().map(TeacherDtos.StudentRow::lastActivityAt).filter(java.util.Objects::nonNull)
                    .max(String::compareTo).orElse(null);
            list.add(new CourseMarks(c.getId(), c.getSubjectCode(), c.getTitle(), c.isPublished(), r.stats().studentCount(),
                    r.stats().tierCounts(), r.stats().averagePercent(), r.stats().quizzesSubmitted(), last));
            students += r.stats().studentCount();
            for (TeacherDtos.StudentRow row : r.students()) {
                correct += row.correctAnswers();
                answered += row.answeredQuestions();
            }
        }
        return new MarksOverview(list, students, answered == 0 ? null : AdaptiveClassifier.percent(correct, answered));
    }

    /** Full gradebook of one course: every student's mark on every quiz, plus quiz and topic statistics. */
    @Transactional(readOnly = true)
    public Gradebook gradebook(Long teacherId, Long courseId) {
        Course course = access.course(teacherId, courseId);
        Map<Long, Long> questionCounts = new HashMap<>();
        for (Object[] row : quizzes.countQuestionsByQuiz(courseId)) {
            questionCounts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }

        List<StudentFact> students = new ArrayList<>();
        Map<String, Long> tierCounts = new LinkedHashMap<>();
        for (LearnerTier t : LearnerTier.values()) {
            tierCounts.put(t.name(), 0L);
        }
        for (Enrollment e : enrollments.findByCourse(courseId)) {
            LearnerState state = learnerStates.build(e);
            int completed = (int) state.modules().stream().filter(m -> state.stateOf(m).status() == ModuleStatus.COMPLETED).count();
            students.add(new StudentFact(e.getId(), e.getStudent().getId(), e.getStudent().getFullName(),
                    e.getStudent().getUsername(), e.getTier(), completed, e.getEnrolledAt()));
            tierCounts.merge(e.getTier().name(), 1L, Long::sum);
        }

        List<QuizFact> quizFacts = new ArrayList<>();
        List<Quiz> all = new ArrayList<>(quizzes.findTeacherQuizzesByCourse(courseId, QuizKind.SPECIAL));
        all.addAll(quizzes.findSpecialByCourse(courseId));
        for (Quiz q : all) {
            quizFacts.add(new QuizFact(q.getId(), q.getTitle(), q.getModule().getPosition(), q.getModule().getTitle(), q.getKind(),
                    q.isPublished(), q.getEnrollment() == null ? null : q.getEnrollment().getId(),
                    questionCounts.getOrDefault(q.getId(), 0L).intValue()));
        }

        List<AttemptFact> attemptFacts = new ArrayList<>();
        for (QuizAttempt a : attempts.findByCourse(courseId)) {
            attemptFacts.add(new AttemptFact(a.getEnrollment().getId(), a.getQuiz().getId(), a.getCorrectCount(),
                    a.getTotalCount(), a.getScorePercent(), a.getSubmittedAt()));
        }
        List<AnswerFactRow> answerFacts = new ArrayList<>();
        for (AttemptAnswer a : answers.findByCourse(courseId)) {
            var q = a.getQuestion();
            answerFacts.add(new AnswerFactRow(a.getAttempt().getEnrollment().getId(), a.getAttempt().getQuiz().getId(), q.getId(),
                    q.getPrompt(), q.getTopic().getId(), q.getTopic().getName(), q.getTopic().getModule().getPosition(),
                    a.isCorrect()));
        }

        GradebookCalculator.Result r = GradebookCalculator.build(students, quizFacts, attemptFacts, answerFacts);
        return new Gradebook(course.getId(), course.getTitle(), course.getSubjectCode(), course.isPublished(),
                new GradebookStats(students.size(), tierCounts, r.averagePercent(), r.medianPercent(), r.quizzesSubmitted(),
                        r.histogram()),
                r.columns(), r.students(), r.quizzes(), r.topics());
    }

    @Transactional(readOnly = true)
    public Roster roster(Long teacherId, Long courseId) {
        Course course = access.course(teacherId, courseId);
        List<StudentRow> rows = new ArrayList<>();
        Map<String, Long> tierCounts = new LinkedHashMap<>();
        for (LearnerTier t : LearnerTier.values()) {
            tierCounts.put(t.name(), 0L);
        }
        long correctSum = 0;
        long answeredSum = 0;
        long quizzesSum = 0;
        for (Enrollment e : enrollments.findByCourse(courseId)) {
            LearnerState state = learnerStates.build(e);
            List<String> weak = TopicAnalytics.weakTopics(performance.topicStats(state)).stream().map(TopicStat::topicName).toList();
            int completed = (int) state.modules().stream().filter(m -> state.stateOf(m).status() == ModuleStatus.COMPLETED).count();
            Instant last = state.attempts().stream().map(QuizAttempt::getSubmittedAt).max(Instant::compareTo).orElse(null);
            rows.add(new StudentRow(e.getStudent().getId(), e.getStudent().getFullName(), e.getStudent().getUsername(),
                    e.getEnrolledAt().toString(), e.getTier(), state.cumulativePercent(), state.correctAnswers(),
                    state.answeredQuestions(), state.quizzesSubmitted(), completed, weak, last == null ? null : last.toString()));
            tierCounts.merge(e.getTier().name(), 1L, Long::sum);
            correctSum += state.correctAnswers();
            answeredSum += state.answeredQuestions();
            quizzesSum += state.quizzesSubmitted();
        }
        BigDecimal average = answeredSum == 0 ? null : AdaptiveClassifier.percent(correctSum, answeredSum);
        return new Roster(course.getId(), course.getTitle(), course.getSubjectCode(),
                new CourseStats(rows.size(), tierCounts, average, quizzesSum), rows);
    }

    @Transactional(readOnly = true)
    public StudentDetail student(Long teacherId, Long courseId, Long studentId) {
        Course course = access.course(teacherId, courseId);
        Enrollment enrollment = enrollments.findInCourse(courseId, studentId)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "This student is not enrolled in this course."));
        LearnerState state = learnerStates.build(enrollment);

        Map<Long, List<Quiz>> specialsByModule = new HashMap<>();
        for (Quiz q : quizzes.findSpecialByEnrollment(enrollment.getId())) {
            specialsByModule.computeIfAbsent(q.getModule().getId(), k -> new ArrayList<>()).add(q);
        }
        Map<Long, Long> questionCounts = new HashMap<>();
        for (Object[] row : quizzes.countQuestionsByQuiz(courseId)) {
            questionCounts.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }

        List<StudentModule> modules = new ArrayList<>();
        for (CourseModule m : state.modules()) {
            PersonalizedModule p = state.personalizationOf(m).orElse(null);
            List<SpecialQuizInfo> specials = new ArrayList<>();
            for (Quiz q : specialsByModule.getOrDefault(m.getId(), List.of())) {
                QuizAttempt a = state.attemptFor(q).orElse(null);
                specials.add(new SpecialQuizInfo(q.getId(), q.getTitle(), questionCounts.getOrDefault(q.getId(), 0L),
                        a != null, a == null ? null : a.getScorePercent()));
            }
            modules.add(new StudentModule(m.getPosition(), m.getTitle(), state.stateOf(m).status(),
                    p == null ? null : p.getStatus(), p == null ? null : p.getTier(),
                    p == null || p.getGeneratedAt() == null ? null : p.getGeneratedAt().toString(),
                    p == null ? null : p.getError(), specials));
        }
        return new StudentDetail(studentId, enrollment.getStudent().getFullName(), enrollment.getStudent().getUsername(),
                enrollment.getEnrolledAt().toString(), course.getId(), course.getTitle(), performance.analytics(state), modules);
    }
}
