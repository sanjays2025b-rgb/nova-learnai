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
import org.springframework.stereotype.Component;

/**
 * Ownership checks for the teacher portal. Anything that belongs to another teacher is reported
 * as not found, so a teacher cannot even learn that another teacher's course or quiz exists.
 */
@Component
public class TeacherAccess {

    private final CourseRepository courses;
    private final CourseModuleRepository modules;
    private final ModuleMaterialRepository materials;
    private final QuizRepository quizzes;

    public TeacherAccess(CourseRepository courses, CourseModuleRepository modules, ModuleMaterialRepository materials,
                         QuizRepository quizzes) {
        this.courses = courses;
        this.modules = modules;
        this.materials = materials;
        this.quizzes = quizzes;
    }

    public Course course(Long teacherId, Long courseId) {
        return courses.findOwned(courseId, teacherId)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "Course not found."));
    }

    public CourseModule module(Long teacherId, Long moduleId) {
        CourseModule module = modules.findWithCourse(moduleId)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "Module not found."));
        if (!module.getCourse().getTeacher().getId().equals(teacherId)) {
            throw ApiException.notFound(ErrorCodes.NOT_FOUND, "Module not found.");
        }
        return module;
    }

    public ModuleMaterial material(Long teacherId, Long materialId) {
        ModuleMaterial material = materials.findWithCourse(materialId)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "Material not found."));
        if (!material.getModule().getCourse().getTeacher().getId().equals(teacherId)) {
            throw ApiException.notFound(ErrorCodes.NOT_FOUND, "Material not found.");
        }
        return material;
    }

    /** A teacher quiz (BASELINE / CHECKPOINT) owned by this teacher. Students' special quizzes are not editable. */
    public Quiz teacherQuiz(Long teacherId, Long quizId) {
        Quiz quiz = quizzes.findWithCourse(quizId)
                .orElseThrow(() -> ApiException.notFound(ErrorCodes.NOT_FOUND, "Quiz not found."));
        if (!quiz.getModule().getCourse().getTeacher().getId().equals(teacherId) || !quiz.isTeacherQuiz()) {
            throw ApiException.notFound(ErrorCodes.NOT_FOUND, "Quiz not found.");
        }
        return quiz;
    }
}
