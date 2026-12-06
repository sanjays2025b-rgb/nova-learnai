package com.capilearnai.learning.web;

import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.common.web.GlobalExceptionHandler;
import com.capilearnai.learning.service.CourseLearningService;
import com.capilearnai.learning.service.PerformanceService;
import com.capilearnai.learning.service.QuizService;
import com.capilearnai.security.AuthenticatedUser;
import com.capilearnai.user.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Web-layer behaviour: validation, error envelope and use of the authenticated principal. */
class StudentControllerTest {

    private final QuizService quizService = mock(QuizService.class);
    private final CourseLearningService courseService = mock(CourseLearningService.class);
    private final PerformanceService performanceService = mock(PerformanceService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new StudentController(courseService, performanceService, quizService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
        AuthenticatedUser user = new AuthenticatedUser(10L, "asha@example.com", "Asha", Role.STUDENT);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                user, null, List.of(new SimpleGrantedAuthority("ROLE_STUDENT"))));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void emptyAnswersFailValidation() throws Exception {
        mvc.perform(post("/api/student/quizzes/1/submissions").contentType(MediaType.APPLICATION_JSON).content("{\"answers\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.error.fieldErrors.answers").exists());
        verify(quizService, never()).submit(anyLong(), anyLong(), any());
    }

    @Test
    void missingOptionIdFailsValidation() throws Exception {
        mvc.perform(post("/api/student/quizzes/1/submissions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[{\"questionId\":5}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.VALIDATION_FAILED));
    }

    @Test
    void malformedJsonIsReported() throws Exception {
        mvc.perform(post("/api/student/quizzes/1/submissions").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.MALFORMED_REQUEST));
    }

    @Test
    void duplicateSubmissionReturns409() throws Exception {
        when(quizService.submit(eq(10L), eq(1L), any()))
                .thenThrow(ApiException.conflict(ErrorCodes.QUIZ_ALREADY_SUBMITTED, "You have already submitted this quiz."));
        mvc.perform(post("/api/student/quizzes/1/submissions").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answers\":[{\"questionId\":5,\"optionId\":51}]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.QUIZ_ALREADY_SUBMITTED));
    }

    @Test
    void attemptLookupUsesAuthenticatedStudentId() throws Exception {
        when(quizService.getAttempt(10L, 99L)).thenThrow(ApiException.notFound(ErrorCodes.NOT_FOUND, "Attempt not found."));
        mvc.perform(get("/api/student/attempts/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.NOT_FOUND));
        verify(quizService).getAttempt(10L, 99L);
    }

    @Test
    void unexpectedErrorsDoNotLeakDetails() throws Exception {
        when(quizService.getQuiz(10L, 3L)).thenThrow(new IllegalStateException("SQL state 42000 at line 7"));
        mvc.perform(get("/api/student/quizzes/3"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.INTERNAL_ERROR))
                .andExpect(jsonPath("$.error.message").value("Something went wrong on our side. Please try again."));
    }

    @Test
    void joiningRequiresBothCodes() throws Exception {
        mvc.perform(post("/api/student/enrollments").contentType(MediaType.APPLICATION_JSON).content("{\"teacherCode\":\"T-ABC123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.VALIDATION_FAILED))
                .andExpect(jsonPath("$.error.fieldErrors.subjectCode").exists());
        verify(courseService, never()).join(anyLong(), any());
    }

    @Test
    void duplicateJoinIsAConflict() throws Exception {
        when(courseService.join(eq(10L), any()))
                .thenThrow(ApiException.conflict(ErrorCodes.ALREADY_ENROLLED, "You have already joined this course."));
        mvc.perform(post("/api/student/enrollments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"teacherCode\":\"T-ABC123\",\"subjectCode\":\"BIO101\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value(ErrorCodes.ALREADY_ENROLLED));
    }
}
