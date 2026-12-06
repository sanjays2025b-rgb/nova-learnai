package com.capilearnai.learning.service;

import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.course.CourseModuleRepository;
import com.capilearnai.course.ModuleMaterialRepository;
import com.capilearnai.course.QuizRepository;
import com.capilearnai.learning.domain.QuizStatus;
import com.capilearnai.learning.persistence.Enrollment;
import com.capilearnai.learning.persistence.EnrollmentRepository;
import com.capilearnai.learning.persistence.PersonalizedModuleRepository;
import com.capilearnai.learning.persistence.QuizAttemptRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Loads a {@link LearnerState}. Every read is scoped to one student's own enrollment. */
@Service
public class LearnerStateService {

    private final EnrollmentRepository enrollments;
    private final CourseModuleRepository modules;
    private final QuizRepository quizzes;
    private final ModuleMaterialRepository materials;
    private final QuizAttemptRepository attempts;
    private final PersonalizedModuleRepository personalized;

    public LearnerStateService(EnrollmentRepository enrollments, CourseModuleRepository modules, QuizRepository quizzes,
                               ModuleMaterialRepository materials, QuizAttemptRepository attempts,
                               PersonalizedModuleRepository personalized) {
        this.enrollments = enrollments;
        this.modules = modules;
        this.quizzes = quizzes;
        this.materials = materials;
        this.attempts = attempts;
        this.personalized = personalized;
    }

    @Transactional(readOnly = true)
    public LearnerState load(Long studentId, Long courseId) {
        return build(requireEnrollment(studentId, courseId));
    }

    @Transactional(readOnly = true)
    public Enrollment requireEnrollment(Long studentId, Long courseId) {
        return enrollments.findByStudentAndCourse(studentId, courseId)
                .orElseThrow(() -> ApiException.forbidden(ErrorCodes.NOT_ENROLLED, "You are not enrolled in this course."));
    }

    /**
     * Builds the state for an enrollment the caller has already loaded (and possibly locked).
     * Must be called inside the caller's transaction.
     */
    public LearnerState build(Enrollment enrollment) {
        Long courseId = enrollment.getCourse().getId();
        return new LearnerState(
                enrollment,
                modules.findByCourse(courseId),
                quizzes.findVisibleToEnrollment(courseId, enrollment.getId(), QuizStatus.PUBLISHED),
                materials.findByCourse(courseId),
                attempts.findByEnrollment(enrollment.getId()),
                personalized.findByEnrollment(enrollment.getId()));
    }
}
