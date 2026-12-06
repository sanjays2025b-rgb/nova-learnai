package com.capilearnai.learning.web.dto;

import com.capilearnai.learning.domain.Difficulty;
import com.capilearnai.learning.domain.QuestionKind;
import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.MaterialKind;
import com.capilearnai.learning.domain.ModuleProgressPolicy.ModuleStatus;
import com.capilearnai.learning.domain.PersonalizationStatus;
import com.capilearnai.learning.domain.QuizKind;
import com.capilearnai.learning.domain.TopicAnalytics.Mastery;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/**
 * Request and response bodies for the student portal. Timestamps are ISO-8601 UTC strings.
 * Quiz questions sent before submission never include which option is correct.
 */
public final class LearningDtos {

    private LearningDtos() {
    }

    // ---------------------------------------------------------------- courses

    public record JoinRequest(
            @NotBlank(message = "Enter your teacher's code") @Size(max = 12, message = "Teacher code is too long") String teacherCode,
            @NotBlank(message = "Enter the subject code") @Size(max = 20, message = "Subject code is too long") String subjectCode) {
    }

    /** One joinable course in the picker shown after a student enters a teacher code. */
    public record CourseOption(Long id, String subjectCode, String title, String description, boolean joined) {
    }

    public record TeacherCourses(String teacherCode, String teacherName, List<CourseOption> courses) {
    }

    public record EnrolledCourse(Long id, String subjectCode, String title, String description, String teacherName,
                                 String teacherCode, LearnerTier tier, String enrolledAt, boolean open) {
    }

    public record PerformanceSummary(long correctAnswers, long answeredQuestions, BigDecimal cumulativePercent,
                                     int quizzesSubmitted, int baselineSubmitted, int baselineRequired) {
    }

    public record ModuleSummary(Long id, int position, String title, String summary, ModuleStatus status,
                                int assignedQuizzes, int submittedQuizzes, int materials,
                                PersonalizationStatus personalization, BigDecimal averageScore) {
    }

    public record Progress(int modulesCompleted, int modulesTotal, int quizzesSubmitted, int quizzesAssigned,
                           BigDecimal percentComplete) {
    }

    public record CourseOverview(EnrolledCourse course, LearnerTier tier, String classifiedAt, PerformanceSummary performance,
                                 Progress progress, Integer currentModulePosition, List<ModuleSummary> modules) {
    }

    // ---------------------------------------------------------------- modules

    /** @param content full text for notes; for files the readable text extracted from the file */
    public record StudentMaterial(Long id, MaterialKind kind, String title, String content, String fileName, Long fileSize) {
    }

    /**
     * The student's AI-adapted version of a module.
     *
     * @param stale true when the notes were made for a different level or older teacher material
     *              (a refresh is queued automatically)
     */
    public record Personalization(PersonalizationStatus status, LearnerTier adaptedForTier, String content, String error,
                                  String generatedAt, String requestedAt, boolean stale, String model) {
    }

    public record QuizCard(Long id, String title, QuizKind kind, long questionCount, boolean submitted, Long attemptId,
                           BigDecimal scorePercent) {
    }

    public record ModuleDetail(Long id, Long courseId, int position, String title, String summary, ModuleStatus status,
                               LearnerTier tier, List<StudentMaterial> materials, Personalization personalization,
                               List<QuizCard> quizzes, boolean aiAvailable) {
    }

    // ---------------------------------------------------------------- quizzes

    public record Option(Long id, String label) {
    }

    /** A test of a coding question, shown to the student and run in their browser. */
    public record CodeTest(String label, String code) {
    }

    /** {@code options} is empty for a coding question; {@code starterCode} and {@code tests} are null for multiple choice. */
    public record QuizQuestion(Long id, int position, String prompt, Difficulty difficulty, String topicName, List<Option> options,
                               QuestionKind kind, String starterCode, List<CodeTest> tests) {
        public QuizQuestion(Long id, int position, String prompt, Difficulty difficulty, String topicName, List<Option> options) {
            this(id, position, prompt, difficulty, topicName, options, QuestionKind.CHOICE, null, null);
        }
    }

    public record QuizView(Long id, Long courseId, Long moduleId, int modulePosition, String moduleTitle, String title,
                           QuizKind kind, boolean alreadySubmitted, Long attemptId, List<QuizQuestion> questions) {
    }

    /** A multiple-choice answer ({@code optionId}) or a coding answer ({@code code} with its test results). */
    public record AnswerSelection(@NotNull(message = "questionId is required") Long questionId,
                                  Long optionId,
                                  @Size(max = 20000, message = "Code is too long (at most 20000 characters)") String code,
                                  @Min(0) Integer testsPassed,
                                  @Min(0) @Max(50) Integer testsTotal) {
        public AnswerSelection(Long questionId, Long optionId) {
            this(questionId, optionId, null, null, null);
        }

        @AssertTrue(message = "Each answer needs a chosen option (optionId) or Python code (code)")
        public boolean isAnswered() {
            return optionId != null || code != null;
        }
    }

    public record SubmitQuizRequest(
            @NotEmpty(message = "answers must not be empty")
            @Size(max = 200, message = "too many answers")
            List<@Valid @NotNull AnswerSelection> answers) {
    }

    public record ReviewItem(Long questionId, int position, String prompt, String topicName, List<Option> options,
                             Long selectedOptionId, Long correctOptionId, boolean correct, String explanation,
                             QuestionKind kind, String code, Integer testsPassed, Integer testsTotal, List<CodeTest> tests) {
    }

    public record Classification(LearnerTier previousTier, LearnerTier currentTier, boolean changed,
                                 BigDecimal cumulativePercent, long correctAnswers, long answeredQuestions,
                                 int baselineSubmitted, int baselineRequired) {
    }

    public record AttemptResult(Long attemptId, Long quizId, String quizTitle, QuizKind quizKind, Long courseId,
                                int modulePosition, String moduleTitle, int correctCount, int totalCount,
                                BigDecimal scorePercent, String submittedAt, List<ReviewItem> review,
                                Classification classification) {
    }

    public record AttemptHistoryItem(Long attemptId, Long quizId, String quizTitle, QuizKind kind, int modulePosition,
                                     String moduleTitle, int correctCount, int totalCount, BigDecimal scorePercent,
                                     String submittedAt) {
    }

    // ---------------------------------------------------------------- analytics

    public record TopicPerformance(Long topicId, String topicName, int modulePosition, int correct, int total,
                                   BigDecimal percent, Mastery mastery) {
    }

    public record ModuleScore(int position, String title, ModuleStatus status, long correct, long total, BigDecimal percent) {
    }

    public record TimelinePoint(Long attemptId, String quizTitle, QuizKind kind, String submittedAt,
                                BigDecimal scorePercent, BigDecimal cumulativePercent) {
    }

    public record TierChange(LearnerTier tier, BigDecimal cumulativePercent, String changedAt) {
    }

    public record Analytics(LearnerTier tier, PerformanceSummary performance, List<TopicPerformance> topics,
                            List<TopicPerformance> weakTopics, List<ModuleScore> modules, List<TimelinePoint> timeline,
                            List<TierChange> tierHistory) {
    }

    public record RecommendationItem(String type, String priority, String title, String reason, String targetType,
                                     Long targetId, Integer modulePosition) {
    }
}
