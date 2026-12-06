package com.capilearnai.teacher;

import com.capilearnai.common.ApiResponse;
import com.capilearnai.common.web.FileResponses;
import com.capilearnai.security.AuthenticatedUser;
import com.capilearnai.teacher.TeacherDtos.CourseDetail;
import com.capilearnai.teacher.TeacherDtos.CourseRequest;
import com.capilearnai.teacher.TeacherDtos.CourseSummary;
import com.capilearnai.teacher.TeacherDtos.CreateQuizRequest;
import com.capilearnai.teacher.TeacherDtos.GenerateQuizRequest;
import com.capilearnai.teacher.TeacherDtos.Material;
import com.capilearnai.teacher.TeacherDtos.ModuleDetail;
import com.capilearnai.teacher.TeacherDtos.ModuleOverview;
import com.capilearnai.teacher.TeacherDtos.ModuleRequest;
import com.capilearnai.teacher.TeacherDtos.NoteRequest;
import com.capilearnai.teacher.TeacherDtos.QuizEditor;
import com.capilearnai.teacher.TeacherDtos.RenameRequest;
import com.capilearnai.teacher.TeacherDtos.Roster;
import com.capilearnai.teacher.TeacherDtos.StudentDetail;
import com.capilearnai.teacher.TeacherDtos.UpdateQuizRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * Teacher portal API. Every operation is scoped to the signed-in teacher's own courses;
 * requests for anything else answer 404.
 */
@RestController
@RequestMapping("/api/teacher")
public class TeacherController {

    private final TeacherCourseService courses;
    private final MaterialService materials;
    private final TeacherQuizService quizzes;
    private final TeacherInsightsService insights;

    public TeacherController(TeacherCourseService courses, MaterialService materials, TeacherQuizService quizzes,
                             TeacherInsightsService insights) {
        this.courses = courses;
        this.materials = materials;
        this.quizzes = quizzes;
        this.insights = insights;
    }

    // ---------------------------------------------------------------- courses

    @GetMapping("/courses")
    public ApiResponse<List<CourseSummary>> courses(@AuthenticationPrincipal AuthenticatedUser user) {
        return ApiResponse.ok(courses.list(user.id()));
    }

    @PostMapping("/courses")
    public ResponseEntity<ApiResponse<CourseDetail>> create(@AuthenticationPrincipal AuthenticatedUser user,
                                                            @Valid @RequestBody CourseRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(courses.create(user.id(), request)));
    }

    @GetMapping("/courses/{courseId}")
    public ApiResponse<CourseDetail> course(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long courseId) {
        return ApiResponse.ok(courses.detail(user.id(), courseId));
    }

    @PutMapping("/courses/{courseId}")
    public ApiResponse<CourseDetail> updateCourse(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long courseId,
                                                  @Valid @RequestBody CourseRequest request) {
        return ApiResponse.ok(courses.update(user.id(), courseId, request));
    }

    @PostMapping("/courses/{courseId}/publish")
    public ApiResponse<CourseDetail> publishCourse(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long courseId) {
        return ApiResponse.ok(courses.setPublished(user.id(), courseId, true));
    }

    @PostMapping("/courses/{courseId}/unpublish")
    public ApiResponse<CourseDetail> unpublishCourse(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long courseId) {
        return ApiResponse.ok(courses.setPublished(user.id(), courseId, false));
    }

    @DeleteMapping("/courses/{courseId}")
    public ApiResponse<Void> deleteCourse(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long courseId) {
        courses.delete(user.id(), courseId);
        return ApiResponse.ok(null);
    }

    // ---------------------------------------------------------------- modules & materials

    @GetMapping("/modules/{moduleId}")
    public ApiResponse<ModuleDetail> module(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long moduleId) {
        return ApiResponse.ok(quizzes.module(user.id(), moduleId));
    }

    @PutMapping("/modules/{moduleId}")
    public ApiResponse<ModuleOverview> updateModule(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long moduleId,
                                                    @Valid @RequestBody ModuleRequest request) {
        return ApiResponse.ok(courses.updateModule(user.id(), moduleId, request));
    }

    @PostMapping("/modules/{moduleId}/notes")
    public ResponseEntity<ApiResponse<Material>> addNote(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long moduleId,
                                                         @Valid @RequestBody NoteRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(materials.addNote(user.id(), moduleId, request)));
    }

    @PostMapping(value = "/modules/{moduleId}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<Material>> upload(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long moduleId,
                                                        @RequestPart("file") MultipartFile file,
                                                        @RequestParam(value = "title", required = false) String title) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(materials.upload(user.id(), moduleId, file, title)));
    }

    @PutMapping("/materials/{materialId}")
    public ApiResponse<Material> updateNote(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long materialId,
                                            @Valid @RequestBody NoteRequest request) {
        return ApiResponse.ok(materials.updateNote(user.id(), materialId, request));
    }

    @PatchMapping("/materials/{materialId}")
    public ApiResponse<Material> renameMaterial(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long materialId,
                                                @Valid @RequestBody RenameRequest request) {
        return ApiResponse.ok(materials.rename(user.id(), materialId, request.title()));
    }

    @DeleteMapping("/materials/{materialId}")
    public ApiResponse<Void> deleteMaterial(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long materialId) {
        materials.delete(user.id(), materialId);
        return ApiResponse.ok(null);
    }

    @GetMapping("/materials/{materialId}/file")
    public ResponseEntity<byte[]> download(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long materialId) {
        return FileResponses.attachment(materials.teacherDownload(user.id(), materialId));
    }

    // ---------------------------------------------------------------- quizzes

    @PostMapping("/modules/{moduleId}/quizzes")
    public ResponseEntity<ApiResponse<QuizEditor>> createQuiz(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long moduleId,
                                                              @Valid @RequestBody(required = false) CreateQuizRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(quizzes.create(user.id(), moduleId, request)));
    }

    @PostMapping("/modules/{moduleId}/quizzes/generate")
    public ResponseEntity<ApiResponse<QuizEditor>> generateQuiz(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long moduleId,
                                                                @Valid @RequestBody GenerateQuizRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ApiResponse.ok(quizzes.generate(user.id(), moduleId, request)));
    }

    @GetMapping("/quizzes/{quizId}")
    public ApiResponse<QuizEditor> quiz(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long quizId) {
        return ApiResponse.ok(quizzes.editor(user.id(), quizId));
    }

    @PutMapping("/quizzes/{quizId}")
    public ApiResponse<QuizEditor> updateQuiz(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long quizId,
                                              @Valid @RequestBody UpdateQuizRequest request) {
        return ApiResponse.ok(quizzes.update(user.id(), quizId, request));
    }

    @PostMapping("/quizzes/{quizId}/publish")
    public ApiResponse<QuizEditor> publishQuiz(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long quizId) {
        return ApiResponse.ok(quizzes.publish(user.id(), quizId));
    }

    @PostMapping("/quizzes/{quizId}/unpublish")
    public ApiResponse<QuizEditor> unpublishQuiz(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long quizId) {
        return ApiResponse.ok(quizzes.unpublish(user.id(), quizId));
    }

    @DeleteMapping("/quizzes/{quizId}")
    public ApiResponse<Void> deleteQuiz(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long quizId) {
        quizzes.delete(user.id(), quizId);
        return ApiResponse.ok(null);
    }

    // ---------------------------------------------------------------- students

    @GetMapping("/courses/{courseId}/students")
    public ApiResponse<Roster> students(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long courseId) {
        return ApiResponse.ok(insights.roster(user.id(), courseId));
    }

    @GetMapping("/marks")
    public ApiResponse<TeacherDtos.MarksOverview> marks(@AuthenticationPrincipal AuthenticatedUser user) {
        return ApiResponse.ok(insights.overview(user.id()));
    }

    @GetMapping("/courses/{courseId}/gradebook")
    public ApiResponse<TeacherDtos.Gradebook> gradebook(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long courseId) {
        return ApiResponse.ok(insights.gradebook(user.id(), courseId));
    }

    @GetMapping("/courses/{courseId}/students/{studentId}")
    public ApiResponse<StudentDetail> student(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable Long courseId,
                                              @PathVariable Long studentId) {
        return ApiResponse.ok(insights.student(user.id(), courseId, studentId));
    }
}
