package com.capilearnai.learning.service;

import com.capilearnai.course.Course;
import com.capilearnai.course.CourseModule;
import com.capilearnai.course.Question;
import com.capilearnai.course.QuestionRepository;
import com.capilearnai.course.Quiz;
import com.capilearnai.course.QuizRepository;
import com.capilearnai.course.Topic;
import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;
import com.capilearnai.learning.domain.AdaptiveClassifier;
import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.QuizKind;
import com.capilearnai.learning.persistence.AttemptAnswerRepository;
import com.capilearnai.learning.persistence.Enrollment;
import com.capilearnai.learning.persistence.EnrollmentRepository;
import com.capilearnai.learning.persistence.QuizAttempt;
import com.capilearnai.learning.persistence.QuizAttemptRepository;
import com.capilearnai.learning.persistence.TierHistory;
import com.capilearnai.learning.persistence.TierHistoryRepository;
import com.capilearnai.learning.web.dto.LearningDtos.AnswerSelection;
import com.capilearnai.learning.web.dto.LearningDtos.AttemptResult;
import com.capilearnai.learning.web.dto.LearningDtos.QuizView;
import com.capilearnai.learning.web.dto.LearningDtos.SubmitQuizRequest;
import com.capilearnai.support.Fixtures;
import com.capilearnai.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QuizServiceTest {

    private static final long STUDENT_ID = 10L;
    private static final long OTHER_STUDENT_ID = 20L;
    private static final long COURSE_ID = 1L;

    private final QuizRepository quizRepo = mock(QuizRepository.class);
    private final QuestionRepository questionRepo = mock(QuestionRepository.class);
    private final EnrollmentRepository enrollmentRepo = mock(EnrollmentRepository.class);
    private final QuizAttemptRepository attemptRepo = mock(QuizAttemptRepository.class);
    private final AttemptAnswerRepository answerRepo = mock(AttemptAnswerRepository.class);
    private final TierHistoryRepository tierRepo = mock(TierHistoryRepository.class);
    private final LearnerStateService stateService = mock(LearnerStateService.class);

    private QuizService service;
    private User student;
    private Enrollment enrollment;
    private List<CourseModule> modules;
    private final List<Quiz> quizzes = new ArrayList<>();
    private final Map<Long, List<Question>> questionsByQuiz = new HashMap<>();
    private final List<QuizAttempt> priorAttempts = new ArrayList<>();
    private Quiz checkpoint;
    private Quiz ownSpecial;
    private Quiz otherStudentsSpecial;
    private Topic t1;
    private CourseModule m1;

    @BeforeEach
    void setUp() {
        service = new QuizService(quizRepo, questionRepo, enrollmentRepo, attemptRepo, answerRepo, tierRepo, stateService,
                org.mockito.Mockito.mock(NextModulePreparer.class));

        Course course = Fixtures.course(COURSE_ID);
        m1 = Fixtures.module(11, course, 1);
        CourseModule m2 = Fixtures.module(12, course, 2);
        modules = List.of(m1, m2);
        t1 = Fixtures.topic(101, m1, "Variables");
        Topic t2 = Fixtures.topic(102, m2, "Functions");

        student = Fixtures.student(STUDENT_ID, "Asha");
        enrollment = Fixtures.enrollment(100, student, course);
        Enrollment otherEnrollment = Fixtures.enrollment(200, Fixtures.student(OTHER_STUDENT_ID, "Ben"), course);

        // The teacher published four Module 1 quizzes, so the baseline is four quizzes / 20 questions.
        for (long id = 1; id <= 4; id++) {
            addQuiz(Fixtures.quiz(id, m1, QuizKind.BASELINE), t1);
        }
        checkpoint = addQuiz(Fixtures.quiz(5, m2, QuizKind.CHECKPOINT), t2);
        ownSpecial = addQuiz(Fixtures.special(6, m2, enrollment), t2);
        // Never part of this learner's visible quizzes (the repository filters it out), but reachable by id.
        otherStudentsSpecial = Fixtures.special(7, m2, otherEnrollment);
        Fixtures.questions(otherStudentsSpecial, t2, 5);
        when(quizRepo.findWithCourse(7L)).thenReturn(Optional.of(otherStudentsSpecial));

        when(enrollmentRepo.findForUpdate(STUDENT_ID, COURSE_ID)).thenReturn(Optional.of(enrollment));
        when(stateService.build(any(Enrollment.class))).thenAnswer(inv -> state());
        when(stateService.load(STUDENT_ID, COURSE_ID)).thenAnswer(inv -> state());
        when(attemptRepo.saveAndFlush(any(QuizAttempt.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private Quiz addQuiz(Quiz quiz, Topic topic) {
        quizzes.add(quiz);
        List<Question> questions = Fixtures.questions(quiz, topic, 5);
        questionsByQuiz.put(quiz.getId(), questions);
        when(quizRepo.findWithCourse(quiz.getId())).thenReturn(Optional.of(quiz));
        when(questionRepo.findByQuizWithOptions(quiz.getId())).thenReturn(questions);
        return quiz;
    }

    private LearnerState state() {
        return new LearnerState(enrollment, modules, quizzes, List.of(), priorAttempts, List.of());
    }

    private Quiz quiz(long id) {
        return quizzes.stream().filter(q -> q.getId() == id).findFirst().orElseThrow();
    }

    private void prior(long quizId, int correct, int total) {
        priorAttempts.add(new QuizAttempt(enrollment, student, quiz(quizId), correct, total,
                AdaptiveClassifier.percent(correct, total), Instant.now()));
    }

    private SubmitQuizRequest answers(long quizId, int correctCount) {
        List<AnswerSelection> selections = new ArrayList<>();
        List<Question> questions = questionsByQuiz.get(quizId);
        for (int i = 0; i < questions.size(); i++) {
            Question q = questions.get(i);
            selections.add(new AnswerSelection(q.getId(), i < correctCount ? Fixtures.correctOption(q) : Fixtures.wrongOption(q)));
        }
        return new SubmitQuizRequest(selections);
    }

    private static void assertApiError(Throwable thrown, int status, String code) {
        assertThat(thrown).isInstanceOf(ApiException.class);
        ApiException ex = (ApiException) thrown;
        assertThat(ex.getStatus()).isEqualTo(status);
        assertThat(ex.getCode()).isEqualTo(code);
    }

    @Nested
    @DisplayName("Classification after the baseline")
    class Classification {

        @Test
        void staysUnclassifiedUntilFourthBaseline() {
            prior(1, 5, 5);
            prior(2, 5, 5);
            AttemptResult result = service.submit(STUDENT_ID, 3L, answers(3, 5));

            assertThat(result.classification().currentTier()).isEqualTo(LearnerTier.UNCLASSIFIED);
            assertThat(result.classification().changed()).isFalse();
            assertThat(result.classification().baselineSubmitted()).isEqualTo(3);
            verify(tierRepo, never()).save(any());
        }

        @Test
        @DisplayName("16/20 = exactly 80% -> TOP")
        void exactlyEightyPercentIsTop() {
            prior(1, 4, 5);
            prior(2, 4, 5);
            prior(3, 4, 5);
            AttemptResult result = service.submit(STUDENT_ID, 4L, answers(4, 4));

            assertThat(result.correctCount()).isEqualTo(4);
            assertThat(result.scorePercent()).isEqualByComparingTo("80.00");
            assertThat(result.classification().cumulativePercent()).isEqualByComparingTo("80.00");
            assertThat(result.classification().previousTier()).isEqualTo(LearnerTier.UNCLASSIFIED);
            assertThat(result.classification().currentTier()).isEqualTo(LearnerTier.TOP);
            assertThat(result.classification().changed()).isTrue();
            assertThat(enrollment.getTier()).isEqualTo(LearnerTier.TOP);
            assertThat(enrollment.getClassifiedAt()).isNotNull();

            ArgumentCaptor<TierHistory> history = ArgumentCaptor.forClass(TierHistory.class);
            verify(tierRepo).save(history.capture());
            assertThat(history.getValue().getTier()).isEqualTo(LearnerTier.TOP);
            assertThat(history.getValue().getCumulativePercent()).isEqualByComparingTo("80.00");
        }

        @Test
        @DisplayName("15/20 = 75% -> AVERAGE")
        void justBelowEightyIsAverage() {
            prior(1, 4, 5);
            prior(2, 4, 5);
            prior(3, 4, 5);
            AttemptResult result = service.submit(STUDENT_ID, 4L, answers(4, 3));
            assertThat(result.classification().currentTier()).isEqualTo(LearnerTier.AVERAGE);
        }

        @Test
        @DisplayName("10/20 = exactly 50% -> AVERAGE")
        void exactlyFiftyPercentIsAverage() {
            prior(1, 2, 5);
            prior(2, 3, 5);
            prior(3, 2, 5);
            AttemptResult result = service.submit(STUDENT_ID, 4L, answers(4, 3));
            assertThat(result.classification().cumulativePercent()).isEqualByComparingTo("50.00");
            assertThat(result.classification().currentTier()).isEqualTo(LearnerTier.AVERAGE);
        }

        @Test
        @DisplayName("9/20 = 45% -> SLOW")
        void belowFiftyIsSlow() {
            prior(1, 2, 5);
            prior(2, 2, 5);
            prior(3, 2, 5);
            AttemptResult result = service.submit(STUDENT_ID, 4L, answers(4, 3));
            assertThat(result.classification().currentTier()).isEqualTo(LearnerTier.SLOW);
        }

        @Test
        @DisplayName("Baseline size follows the teacher's published Module 1 quizzes")
        void baselineSizeIsDynamic() {
            quizzes.removeIf(q -> q.getId() == 3L || q.getId() == 4L);
            prior(1, 4, 5);
            AttemptResult result = service.submit(STUDENT_ID, 2L, answers(2, 3)); // 7/10 = 70%
            assertThat(result.classification().baselineRequired()).isEqualTo(2);
            assertThat(result.classification().currentTier()).isEqualTo(LearnerTier.AVERAGE);
            assertThat(result.classification().changed()).isTrue();
        }

        @Test
        @DisplayName("A Module 1 quiz added after classification does not un-classify the learner")
        void classificationIsStickyWhenTeacherAddsBaselineQuiz() {
            for (long id = 1; id <= 3; id++) {
                prior(id, 5, 5);
            }
            prior(4, 0, 5); // 15/20 = 75%
            enrollment.applyTier(LearnerTier.AVERAGE, Instant.now());
            addQuiz(Fixtures.quiz(8, m1, QuizKind.BASELINE), t1); // published later, not yet taken

            AttemptResult result = service.submit(STUDENT_ID, checkpoint.getId(), answers(checkpoint.getId(), 5));
            // Module 2 stays open and the cumulative score is still recalculated: 20/25 = 80% -> TOP
            assertThat(result.classification().cumulativePercent()).isEqualByComparingTo("80.00");
            assertThat(result.classification().currentTier()).isEqualTo(LearnerTier.TOP);
        }

        @Test
        @DisplayName("Classification updates from cumulative performance in later modules")
        void reclassifiesOnLaterQuiz() {
            for (long id = 1; id <= 4; id++) {
                prior(id, 4, 5); // 16/20 = 80%
            }
            enrollment.applyTier(LearnerTier.TOP, Instant.now());

            // 1/5 on the checkpoint -> 17/25 = 68% -> AVERAGE
            AttemptResult result = service.submit(STUDENT_ID, checkpoint.getId(), answers(checkpoint.getId(), 1));
            assertThat(result.classification().previousTier()).isEqualTo(LearnerTier.TOP);
            assertThat(result.classification().currentTier()).isEqualTo(LearnerTier.AVERAGE);
            assertThat(result.classification().cumulativePercent()).isEqualByComparingTo("68.00");
            verify(tierRepo).save(any(TierHistory.class));
        }
    }

    @Nested
    @DisplayName("Duplicate prevention and access rules")
    class Guards {

        @Test
        void secondSubmissionOfSameQuizIsRejected() {
            when(attemptRepo.existsByStudentIdAndQuizId(STUDENT_ID, 1L)).thenReturn(true);

            Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(
                    () -> service.submit(STUDENT_ID, 1L, answers(1, 5)));

            assertApiError(thrown, 409, ErrorCodes.QUIZ_ALREADY_SUBMITTED);
            verify(attemptRepo, never()).saveAndFlush(any());
            verify(tierRepo, never()).save(any());
        }

        @Test
        void submissionLocksTheEnrollmentRow() {
            service.submit(STUDENT_ID, 1L, answers(1, 5));
            verify(enrollmentRepo).findForUpdate(STUDENT_ID, COURSE_ID);
        }

        @Test
        void studentWhoIsNotEnrolledCannotSubmit() {
            when(enrollmentRepo.findForUpdate(OTHER_STUDENT_ID, COURSE_ID)).thenReturn(Optional.empty());
            Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(
                    () -> service.submit(OTHER_STUDENT_ID, 1L, answers(1, 5)));
            assertApiError(thrown, 403, ErrorCodes.NOT_ENROLLED);
        }

        @Test
        void moduleTwoQuizIsLockedBeforeClassification() {
            Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(
                    () -> service.submit(STUDENT_ID, checkpoint.getId(), answers(checkpoint.getId(), 5)));
            assertApiError(thrown, 403, ErrorCodes.MODULE_LOCKED);
        }

        @Test
        void anotherStudentsSpecialQuizLooksMissing() {
            for (long id = 1; id <= 4; id++) {
                prior(id, 3, 5);
            }
            enrollment.applyTier(LearnerTier.AVERAGE, Instant.now());
            Throwable view = org.assertj.core.api.Assertions.catchThrowable(() -> service.getQuiz(STUDENT_ID, 7L));
            assertApiError(view, 404, ErrorCodes.NOT_FOUND);
            Throwable submit = org.assertj.core.api.Assertions.catchThrowable(
                    () -> service.submit(STUDENT_ID, 7L, new SubmitQuizRequest(List.of(new AnswerSelection(701L, 7011L)))));
            assertApiError(submit, 404, ErrorCodes.NOT_FOUND);
            verify(attemptRepo, never()).saveAndFlush(any());
        }

        @Test
        void draftQuizLooksMissing() {
            Quiz draft = com.capilearnai.course.Quiz.teacherDraft(m1, QuizKind.BASELINE, "Draft", com.capilearnai.learning.domain.QuizOrigin.AI, 9);
            org.springframework.test.util.ReflectionTestUtils.setField(draft, "id", 9L);
            when(quizRepo.findWithCourse(9L)).thenReturn(Optional.of(draft));
            Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(() -> service.getQuiz(STUDENT_ID, 9L));
            assertApiError(thrown, 404, ErrorCodes.NOT_FOUND);
        }

        @Test
        void ownSpecialQuizCanBeTakenOnceModuleIsOpen() {
            for (long id = 1; id <= 4; id++) {
                prior(id, 3, 5);
            }
            enrollment.applyTier(LearnerTier.AVERAGE, Instant.now());
            AttemptResult result = service.submit(STUDENT_ID, ownSpecial.getId(), answers(ownSpecial.getId(), 5));
            assertThat(result.correctCount()).isEqualTo(5);
            // 17/25 = 68%
            assertThat(result.classification().cumulativePercent()).isEqualByComparingTo("68.00");
        }

        @Test
        void questionAnsweredTwiceIsRejected() {
            Question first = questionsByQuiz.get(1L).get(0);
            List<AnswerSelection> selections = new ArrayList<>(answers(1, 5).answers());
            selections.add(new AnswerSelection(first.getId(), Fixtures.wrongOption(first)));

            Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(
                    () -> service.submit(STUDENT_ID, 1L, new SubmitQuizRequest(selections)));
            assertApiError(thrown, 400, ErrorCodes.INVALID_SUBMISSION);
            verify(attemptRepo, never()).saveAndFlush(any());
        }

        @Test
        void incompleteSubmissionIsRejected() {
            List<AnswerSelection> selections = new ArrayList<>(answers(1, 5).answers());
            selections.remove(0);
            Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(
                    () -> service.submit(STUDENT_ID, 1L, new SubmitQuizRequest(selections)));
            assertApiError(thrown, 400, ErrorCodes.INVALID_SUBMISSION);
        }

        @Test
        void unknownQuizIsNotFound() {
            when(quizRepo.findWithCourse(999L)).thenReturn(Optional.empty());
            Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(
                    () -> service.submit(STUDENT_ID, 999L, new SubmitQuizRequest(List.of(new AnswerSelection(1L, 1L)))));
            assertApiError(thrown, 404, ErrorCodes.NOT_FOUND);
        }
    }

    @Nested
    @DisplayName("Student data isolation")
    class Isolation {

        @Test
        void anotherStudentsAttemptIsIndistinguishableFromMissing() {
            when(attemptRepo.findOwned(anyLong(), anyLong())).thenReturn(Optional.empty());
            Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(() -> service.getAttempt(OTHER_STUDENT_ID, 555L));
            assertApiError(thrown, 404, ErrorCodes.NOT_FOUND);
            verify(attemptRepo).findOwned(555L, OTHER_STUDENT_ID);
        }

        @Test
        void quizViewNeverRevealsCorrectAnswers() {
            QuizView view = service.getQuiz(STUDENT_ID, 1L);
            assertThat(view.alreadySubmitted()).isFalse();
            assertThat(view.questions()).hasSize(5);
            // Option DTOs only carry id and label.
            assertThat(view.questions().get(0).options()).allSatisfy(o -> {
                assertThat(o.id()).isNotNull();
                assertThat(o.label()).isNotBlank();
            });
        }

        @Test
        void submittedQuizIsReturnedWithoutQuestions() {
            prior(1, 5, 5);
            QuizView view = service.getQuiz(STUDENT_ID, 1L);
            assertThat(view.alreadySubmitted()).isTrue();
            assertThat(view.questions()).isEmpty();
        }
    }
}
