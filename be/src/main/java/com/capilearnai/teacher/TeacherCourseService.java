package com.capilearnai.teacher;

import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.course.Course;
import com.capilearnai.course.CourseModule;
import com.capilearnai.course.CourseModuleRepository;
import com.capilearnai.course.CourseRepository;
import com.capilearnai.course.ModuleMaterial;
import com.capilearnai.course.ModuleMaterialRepository;
import com.capilearnai.course.Quiz;
import com.capilearnai.course.QuizRepository;
import com.capilearnai.learning.domain.QuizKind;
import com.capilearnai.learning.persistence.EnrollmentRepository;
import com.capilearnai.teacher.TeacherDtos.CourseDetail;
import com.capilearnai.teacher.TeacherDtos.CourseRequest;
import com.capilearnai.teacher.TeacherDtos.CourseSummary;
import com.capilearnai.teacher.TeacherDtos.ModuleOverview;
import com.capilearnai.teacher.TeacherDtos.ModuleRequest;
import com.capilearnai.teacher.TeacherDtos.PublishCheck;
import com.capilearnai.user.User;
import com.capilearnai.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Courses and their five modules, as managed by the owning teacher. */
@Service
public class TeacherCourseService {

    static final String[] DEFAULT_MODULE_TITLES = {
            "Module 1: Foundations", "Module 2", "Module 3", "Module 4", "Module 5"};

    private final CourseRepository courses;
    private final CourseModuleRepository modules;
    private final ModuleMaterialRepository materials;
    private final QuizRepository quizzes;
    private final EnrollmentRepository enrollments;
    private final UserRepository users;
    private final TeacherAccess access;

    public TeacherCourseService(CourseRepository courses, CourseModuleRepository modules, ModuleMaterialRepository materials,
                                QuizRepository quizzes, EnrollmentRepository enrollments, UserRepository users,
                                TeacherAccess access) {
        this.courses = courses;
        this.modules = modules;
        this.materials = materials;
        this.quizzes = quizzes;
        this.enrollments = enrollments;
        this.users = users;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<CourseSummary> list(Long teacherId) {
        List<CourseSummary> result = new ArrayList<>();
        for (Course c : courses.findByTeacher(teacherId)) {
            List<ModuleMaterial> mats = materials.findByCourse(c.getId());
            long withMaterial = mats.stream().map(m -> m.getModule().getId()).distinct().count();
            long published = quizzes.findTeacherQuizzesByCourse(c.getId(), QuizKind.SPECIAL).stream().filter(Quiz::isPublished).count();
            result.add(new CourseSummary(c.getId(), c.getSubjectCode(), c.getTitle(), c.getDescription(), c.isPublished(),
                    enrollments.countByCourse(c.getId()), (int) withMaterial, (int) published, c.getCreatedAt().toString()));
        }
        return result;
    }

    /** Creates a course with its five modules. The subject code must be unique among this teacher's courses. */
    @Transactional
    public CourseDetail create(Long teacherId, CourseRequest request) {
        User teacher = users.findById(teacherId)
                .orElseThrow(() -> ApiException.unauthorized(ErrorCodes.UNAUTHORIZED, "Your account no longer exists."));
        String code = normaliseCode(request.subjectCode());
        if (courses.existsByTeacherIdAndSubjectCode(teacherId, code)) {
            throw ApiException.conflict(ErrorCodes.SUBJECT_CODE_TAKEN, "You already have a course with subject code " + code + ".");
        }
        Course course = courses.saveAndFlush(new Course(teacher, code, request.title().trim(), blankToEmpty(request.description())));
        for (int position = 1; position <= CourseModule.MODULE_COUNT; position++) {
            modules.save(new CourseModule(course, position, DEFAULT_MODULE_TITLES[position - 1], ""));
        }
        modules.flush();
        return detail(teacherId, course.getId());
    }

    @Transactional
    public CourseDetail update(Long teacherId, Long courseId, CourseRequest request) {
        Course course = access.course(teacherId, courseId);
        String code = normaliseCode(request.subjectCode());
        if (!code.equals(course.getSubjectCode())) {
            if (enrollments.countByCourse(courseId) > 0) {
                throw ApiException.conflict(ErrorCodes.COURSE_IN_USE,
                        "Students have already joined with subject code " + course.getSubjectCode() + ", so it can't be changed.");
            }
            if (courses.existsByTeacherIdAndSubjectCodeAndIdNot(teacherId, code, courseId)) {
                throw ApiException.conflict(ErrorCodes.SUBJECT_CODE_TAKEN, "You already have a course with subject code " + code + ".");
            }
        }
        course.update(code, request.title().trim(), blankToEmpty(request.description()));
        courses.flush();
        return detail(teacherId, courseId);
    }

    @Transactional(readOnly = true)
    public CourseDetail detail(Long teacherId, Long courseId) {
        Course course = access.course(teacherId, courseId);
        List<CourseModule> mods = modules.findByCourse(courseId);
        Map<Long, Integer> materialCounts = new HashMap<>();
        for (ModuleMaterial m : materials.findByCourse(courseId)) {
            materialCounts.merge(m.getModule().getId(), 1, Integer::sum);
        }
        Map<Long, int[]> quizCounts = new HashMap<>();
        for (Quiz q : quizzes.findTeacherQuizzesByCourse(courseId, QuizKind.SPECIAL)) {
            int[] c = quizCounts.computeIfAbsent(q.getModule().getId(), k -> new int[2]);
            c[q.isPublished() ? 0 : 1]++;
        }
        List<ModuleOverview> overviews = new ArrayList<>();
        for (CourseModule m : mods) {
            int[] qc = quizCounts.getOrDefault(m.getId(), new int[2]);
            overviews.add(new ModuleOverview(m.getId(), m.getPosition(), m.getTitle(), m.getSummary(),
                    materialCounts.getOrDefault(m.getId(), 0), qc[0], qc[1]));
        }
        return new CourseDetail(course.getId(), course.getSubjectCode(), course.getTitle(), course.getDescription(),
                course.isPublished(), course.getTeacher().getTeacherCode(), enrollments.countByCourse(courseId), overviews,
                publishCheck(overviews));
    }

    /** Opening a course to students requires Module 1 material and at least one published Module 1 quiz. */
    @Transactional
    public CourseDetail setPublished(Long teacherId, Long courseId, boolean published) {
        Course course = access.course(teacherId, courseId);
        if (published) {
            PublishCheck check = detail(teacherId, courseId).publishCheck();
            if (!check.canPublish()) {
                throw ApiException.badRequest(ErrorCodes.COURSE_NOT_READY, String.join(" ", check.issues()));
            }
        }
        course.setPublished(published);
        courses.flush();
        return detail(teacherId, courseId);
    }

    @Transactional
    public void delete(Long teacherId, Long courseId) {
        Course course = access.course(teacherId, courseId);
        if (enrollments.countByCourse(courseId) > 0) {
            throw ApiException.conflict(ErrorCodes.COURSE_IN_USE,
                    "Students are enrolled in this course, so it can't be deleted. Unpublish it to stop new students joining.");
        }
        courses.delete(course);
    }

    @Transactional
    public ModuleOverview updateModule(Long teacherId, Long moduleId, ModuleRequest request) {
        CourseModule module = access.module(teacherId, moduleId);
        module.update(request.title().trim(), blankToEmpty(request.summary()));
        modules.flush();
        CourseDetail detail = detail(teacherId, module.getCourse().getId());
        return detail.modules().stream().filter(m -> m.id().equals(moduleId)).findFirst().orElseThrow();
    }

    static PublishCheck publishCheck(List<ModuleOverview> modules) {
        List<String> issues = new ArrayList<>();
        ModuleOverview first = modules.stream().filter(m -> m.position() == 1).findFirst().orElse(null);
        if (first == null || first.materialCount() == 0) {
            issues.add("Add study material to Module 1.");
        }
        if (first == null || first.publishedQuizzes() == 0) {
            issues.add("Publish at least one Module 1 quiz (students are classified from Module 1 quizzes).");
        }
        return new PublishCheck(issues.isEmpty(), issues);
    }

    public static String normaliseCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT);
    }

    private static String blankToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
