package com.capilearnai.learning.web;

import com.capilearnai.common.ApiResponse;
import com.capilearnai.common.web.FileResponses;
import com.capilearnai.learning.service.CourseLearningService;
import com.capilearnai.learning.service.PerformanceService;
import com.capilearnai.learning.service.QuizService;
import com.capilearnai.learning.web.dto.LearningDtos.Analytics;
import com.capilearnai.learning.web.dto.LearningDtos.AttemptHistoryItem;
import com.capilearnai.learning.web.dto.LearningDtos.AttemptResult;
import com.capilearnai.learning.web.dto.LearningDtos.CourseOverview;
import com.capilearnai.learning.web.dto.LearningDtos.EnrolledCourse;
import com.capilearnai.learning.web.dto.LearningDtos.JoinRequest;
import com.capilearnai.learning.web.dto.LearningDtos.ModuleDetail;
import com.capilearnai.learning.web.dto.LearningDtos.QuizView;
import com.capilearnai.learning.web.dto.LearningDtos.RecommendationItem;
import com.capilearnai.learning.web.dto.LearningDtos.SubmitQuizRequest;
import com.capilearnai.learning.web.dto.LearningDtos.TeacherCourses;
import com.capilearnai.learning.web.dto.LearningDtos.TopicPerformance;
import com.capilearnai.security.AuthenticatedUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Student portal API. The student is always the authenticated user; no endpoint accepts a
 * student id, so one student can never address another student's data.
 */
@RestController
@RequestMapping("/api/student")
public class StudentController {

    private final CourseLearningService courses;
    private final PerformanceService performance;
    private final QuizService quizzes;

    public StudentController(CourseLearningService courses, PerformanceService performance, QuizService quizzes) {
        this.courses = courses;
        this.performance = performance;
        this.quizzes = quizzes;
    }

    @GetMapping("/courses")
    public ApiResponse<List<EnrolledCourse>> myCourses(@AuthenticationPrincipal AuthenticatedUser user) {
        return ApiResponse.ok(courses.myCourses(user.id()));
    }

    @GetMapping("/teachers/{teacherCode}/courses")
    public ApiResponse<TeacherCourses> teacherCourses(@AuthenticationPrincipal AuthenticatedUser user,
                                                      @PathVariable @Size(max = 12) String teacherCode) {
        return ApiResponse.ok(courses.teacherCourses(user.id(), teacherCode));
    }

    @PostMapping("/enrollments")
    public ResponseEntity<ApiResponse<EnrolledCourse>> join(@AuthenticationPrincipal AuthenticatedUser user,
                                                            @Valid @RequestBody JoinRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(courses.join(user.id(), request)));
    }

    @GetMapping("/courses/{courseId}/overview")
    public ApiResponse<CourseOverview> overview(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long courseId) {
        return ApiResponse.ok(courses.overview(user.id(), courseId));
    }

    @GetMapping("/courses/{courseId}/modules/{position}")
    public ApiResponse<ModuleDetail> module(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long courseId,
                                           @PathVariable @Min(1) @Max(5) int position) {
        return ApiResponse.ok(courses.module(user.id(), courseId, position));
    }

    @PostMapping("/courses/{courseId}/modules/{position}/personalization")
    public ApiResponse<ModuleDetail> regenerate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long courseId,
                                               @PathVariable @Min(1) @Max(5) int position) {
        return ApiResponse.ok(courses.regenerate(user.id(), courseId, position));
    }

    @GetMapping("/materials/{materialId}/file")
    public ResponseEntity<byte[]> download(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long materialId) {
        return FileResponses.attachment(courses.downloadMaterial(user.id(), materialId));
    }

    @GetMapping("/courses/{courseId}/analytics")
    public ApiResponse<Analytics> analytics(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long courseId) {
        return ApiResponse.ok(performance.analytics(user.id(), courseId));
    }

    @GetMapping("/courses/{courseId}/weak-topics")
    public ApiResponse<List<TopicPerformance>> weakTopics(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long courseId) {
        return ApiResponse.ok(performance.weakTopics(user.id(), courseId));
    }

    @GetMapping("/courses/{courseId}/recommendations")
    public ApiResponse<List<RecommendationItem>> recommendations(@AuthenticationPrincipal AuthenticatedUser user,
                                                                 @PathVariable Long courseId) {
        return ApiResponse.ok(performance.recommendations(user.id(), courseId));
    }

    @GetMapping("/courses/{courseId}/attempts")
    public ApiResponse<List<AttemptHistoryItem>> attempts(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long courseId) {
        return ApiResponse.ok(quizzes.history(user.id(), courseId));
    }

    @GetMapping("/quizzes/{quizId}")
    public ApiResponse<QuizView> quiz(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long quizId) {
        return ApiResponse.ok(quizzes.getQuiz(user.id(), quizId));
    }

    @PostMapping("/quizzes/{quizId}/submissions")
    public ResponseEntity<ApiResponse<AttemptResult>> submit(@AuthenticationPrincipal AuthenticatedUser user,
                                                             @PathVariable Long quizId,
                                                             @Valid @RequestBody SubmitQuizRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(quizzes.submit(user.id(), quizId, request)));
    }

    @GetMapping("/attempts/{attemptId}")
    public ApiResponse<AttemptResult> attempt(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long attemptId) {
        return ApiResponse.ok(quizzes.getAttempt(user.id(), attemptId));
    }
}
