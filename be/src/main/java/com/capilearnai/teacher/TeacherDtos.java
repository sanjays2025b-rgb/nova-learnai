package com.capilearnai.teacher;

import com.capilearnai.learning.domain.Difficulty;
import com.capilearnai.learning.domain.GenerationState;
import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.MaterialKind;
import com.capilearnai.learning.domain.ModuleProgressPolicy.ModuleStatus;
import com.capilearnai.learning.domain.PersonalizationStatus;
import com.capilearnai.learning.domain.QuestionKind;
import com.capilearnai.learning.domain.QuizKind;
import com.capilearnai.learning.domain.QuizOrigin;
import com.capilearnai.learning.domain.QuizStatus;
import com.capilearnai.learning.domain.TopicAnalytics;
import com.capilearnai.learning.web.dto.LearningDtos.Analytics;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Request and response bodies for the teacher portal. Timestamps are ISO-8601 UTC strings. */
public final class TeacherDtos {

    private TeacherDtos() {
    }

    // ---------------------------------------------------------------- courses & modules

    public record CourseRequest(
            @NotBlank(message = "Subject code is required")
            @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9-]{1,19}$", message = "Use 2-20 letters, digits or hyphens, e.g. CS101")
            String subjectCode,
            @NotBlank(message = "Course title is required") @Size(max = 160, message = "Title is too long") String title,
            @Size(max = 4000, message = "Description is too long") String description) {
    }

    public record CourseSummary(Long id, String subjectCode, String title, String description, boolean published,
                                long studentCount, int modulesWithMaterial, int publishedQuizzes, String createdAt) {
    }

    public record ModuleOverview(Long id, int position, String title, String summary, int materialCount,
                                 int publishedQuizzes, int draftQuizzes) {
    }

    public record PublishCheck(boolean canPublish, List<String> issues) {
    }

    public record CourseDetail(Long id, String subjectCode, String title, String description, boolean published,
                               String teacherCode, long studentCount, List<ModuleOverview> modules, PublishCheck publishCheck) {
    }

    public record ModuleRequest(
            @NotBlank(message = "Module title is required") @Size(max = 160, message = "Title is too long") String title,
            @Size(max = 2000, message = "Summary is too long") String summary) {
    }

    // ---------------------------------------------------------------- materials

    public record NoteRequest(
            @NotBlank(message = "Title is required") @Size(max = 200, message = "Title is too long") String title,
            @NotBlank(message = "Write some content") @Size(max = 200_000, message = "Note is too long (200,000 characters max)")
            String content) {
    }

    public record RenameRequest(@NotBlank(message = "Title is required") @Size(max = 200, message = "Title is too long") String title) {
    }

    /**
     * @param content   full text for notes; a preview of the extracted text for files
     * @param textChars length of the text the AI can read (0 means a file had no readable text)
     */
    public record Material(Long id, MaterialKind kind, String title, String content, boolean contentTruncated,
                           String fileName, String contentType, Long fileSize, int textChars,
                           String createdAt, String updatedAt) {
    }

    // ---------------------------------------------------------------- quizzes

    public record QuizSummary(Long id, String title, QuizKind kind, QuizStatus status, QuizOrigin origin,
                              GenerationState generation, String generationError, long questionCount,
                              long attemptCount, String createdAt, String publishedAt) {
    }

    public record ModuleDetail(Long id, Long courseId, String courseTitle, String subjectCode, int position, String title,
                               String summary, QuizKind quizKind, List<Material> materials, List<QuizSummary> quizzes,
                               int aiReadableChars, boolean aiAvailable, String aiDetail) {
    }

    public record CreateQuizRequest(@Size(max = 160, message = "Title is too long") String title) {
    }

    public record GenerateQuizRequest(
            @Size(max = 160, message = "Title is too long") String title,
            @NotNull(message = "Choose how many questions") @Min(value = 3, message = "At least 3 questions")
            @Max(value = 15, message = "At most 15 questions per quiz") Integer questionCount,
            @Size(max = 500, message = "Instructions are too long") String instructions) {
    }

    /** One test of a coding question: a label students see, and Python that must run without an error. */
    public record TestInput(
            @NotBlank(message = "Each test needs a short description") @Size(max = 200, message = "Test description is too long") String label,
            @NotBlank(message = "Each test needs Python code, e.g. assert add(2, 3) == 5") @Size(max = 4000, message = "Test code is too long") String code) {
    }

    /**
     * A question as the teacher edits it. {@code kind} is CHOICE (options + correctIndex) or CODE (starterCode + tests);
     * a missing kind means CHOICE.
     */
    public record QuestionInput(
            @NotBlank(message = "Each question needs a topic") @Size(max = 120, message = "Topic is too long") String topic,
            @NotBlank(message = "Each question needs a prompt") @Size(max = 4000, message = "Question is too long") String prompt,
            @Size(max = 6, message = "Give at most 6 options")
            List<@NotBlank(message = "Options cannot be empty") @Size(max = 500, message = "Option is too long") String> options,
            @Min(0) @Max(5) Integer correctIndex,
            @Size(max = 4000, message = "Explanation is too long") String explanation,
            @NotNull(message = "Choose a difficulty") Difficulty difficulty,
            QuestionKind kind,
            @Size(max = 10000, message = "Starter code is too long") String starterCode,
            @Size(max = 20, message = "At most 20 tests per question") List<@Valid @NotNull TestInput> tests) {
        public QuestionInput(String topic, String prompt, List<String> options, Integer correctIndex, String explanation,
                             Difficulty difficulty) {
            this(topic, prompt, options, correctIndex, explanation, difficulty, QuestionKind.CHOICE, null, null);
        }

        public boolean isCode() {
            return kind == QuestionKind.CODE;
        }
    }

    public record UpdateQuizRequest(
            @NotBlank(message = "Quiz title is required") @Size(max = 160, message = "Title is too long") String title,
            @NotNull(message = "Questions are required") @Size(max = 50, message = "At most 50 questions")
            List<@Valid @NotNull QuestionInput> questions) {
    }

    public record QuestionView(Long id, String topic, String prompt, List<String> options, int correctIndex,
                               String explanation, Difficulty difficulty, QuestionKind kind, String starterCode,
                               List<TestInput> tests) {
    }

    public record QuizEditor(Long id, Long courseId, String courseTitle, Long moduleId, int modulePosition, String moduleTitle,
                             String title, QuizKind kind, QuizStatus status, QuizOrigin origin, GenerationState generation,
                             String generationError, long attemptCount, boolean locked, List<QuestionView> questions) {
    }

    // ---------------------------------------------------------------- students

    public record StudentRow(Long studentId, String fullName, String username, String enrolledAt, LearnerTier tier,
                             BigDecimal cumulativePercent, long correctAnswers, long answeredQuestions,
                             int quizzesSubmitted, int modulesCompleted, List<String> weakTopics, String lastActivityAt) {
    }

    public record CourseStats(long studentCount, Map<String, Long> tierCounts, BigDecimal averagePercent,
                              long quizzesSubmitted) {
    }

    public record Roster(Long courseId, String courseTitle, String subjectCode, CourseStats stats, List<StudentRow> students) {
    }

    public record SpecialQuizInfo(Long id, String title, long questionCount, boolean submitted, BigDecimal scorePercent) {
    }

    public record StudentModule(int position, String title, ModuleStatus status, PersonalizationStatus personalization,
                                LearnerTier adaptedForTier, String personalizedAt, String personalizationError,
                                List<SpecialQuizInfo> specialQuizzes) {
    }

    public record StudentDetail(Long studentId, String fullName, String username, String enrolledAt, Long courseId,
                                String courseTitle, Analytics analytics, List<StudentModule> modules) {
    }


    // ---------------------------------------------------------------- marks portal

    /** A teacher quiz shown as a gradebook column. */
    public record GradebookColumn(Long quizId, String title, int modulePosition, String moduleTitle, QuizKind kind,
                                  int questionCount, boolean published) {
    }

    public record GradeCell(BigDecimal percent, int correct, int total, String submittedAt) {
    }

    public record ModuleMark(int position, BigDecimal percent, long correct, long total) {
    }

    /** One student's marks. {@code grades} is keyed by quiz id; a missing key means not submitted. */
    public record GradebookRow(Long studentId, String fullName, String username, LearnerTier tier,
                               BigDecimal cumulativePercent, long correctAnswers, long answeredQuestions, Integer rank,
                               Map<String, GradeCell> grades, List<ModuleMark> modules, int specialSubmitted,
                               int specialAssigned, BigDecimal specialPercent, int quizzesSubmitted, int modulesCompleted,
                               List<String> weakTopics, String lastActivityAt, String enrolledAt) {
    }

    public record QuestionStat(Long questionId, String prompt, String topic, int answered, int correct,
                               BigDecimal correctPercent) {
    }

    public record QuizStat(Long quizId, String title, int modulePosition, int submissions, int notSubmitted,
                           BigDecimal averagePercent, BigDecimal lowestPercent, BigDecimal highestPercent,
                           List<QuestionStat> hardestQuestions) {
    }

    public record ClassTopic(Long topicId, String topic, int modulePosition, int correct, int total, BigDecimal percent,
                             TopicAnalytics.Mastery mastery, int studentsWeak) {
    }

    public record GradebookStats(long studentCount, Map<String, Long> tierCounts, BigDecimal averagePercent,
                                 BigDecimal medianPercent, long quizzesSubmitted, List<Integer> histogram) {
    }

    public record Gradebook(Long courseId, String courseTitle, String subjectCode, boolean published, GradebookStats stats,
                            List<GradebookColumn> columns, List<GradebookRow> students, List<QuizStat> quizzes,
                            List<ClassTopic> topics) {
    }

    /** One course on the marks overview. */
    public record CourseMarks(Long courseId, String subjectCode, String title, boolean published, long studentCount,
                              Map<String, Long> tierCounts, BigDecimal averagePercent, long quizzesSubmitted,
                              String lastActivityAt) {
    }

    public record MarksOverview(List<CourseMarks> courses, long totalStudents, BigDecimal averagePercent) {
    }
}
