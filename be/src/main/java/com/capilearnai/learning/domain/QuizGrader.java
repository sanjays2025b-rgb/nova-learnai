package com.capilearnai.learning.domain;

import com.capilearnai.common.error.ApiException;
import com.capilearnai.common.error.ErrorCodes;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates and grades a quiz submission.
 *
 * A submission must answer every question of the quiz exactly once and must not contain questions from other
 * quizzes. A multiple-choice answer must pick one of its question's options. A coding answer must carry the code
 * and the test counts for exactly that question's tests; it is correct only when every test passed. Anything else is
 * rejected rather than silently scored.
 *
 * Coding answers are run in the student's browser, so their test counts are reported by the client: they are
 * checked for consistency here, but a determined student could fake them (see README, "Coding exercises").
 */
public final class QuizGrader {

    /** Longest code accepted for one answer. */
    public static final int MAX_CODE_LENGTH = 20_000;

    /** The grading view of a question. */
    public record GradableQuestion(long questionId, long topicId, QuestionKind kind, Set<Long> optionIds,
                                   Long correctOptionId, int testCount) {
        public GradableQuestion {
            optionIds = optionIds == null ? Set.of() : Set.copyOf(optionIds);
            if (kind == QuestionKind.CHOICE && (correctOptionId == null || !optionIds.contains(correctOptionId))) {
                throw new IllegalArgumentException("correct option " + correctOptionId + " is not an option of question " + questionId);
            }
            if (kind == QuestionKind.CODE && testCount < 1) {
                throw new IllegalArgumentException("coding question " + questionId + " has no tests");
            }
        }

        /** A multiple-choice question. */
        public GradableQuestion(long questionId, long topicId, Set<Long> optionIds, long correctOptionId) {
            this(questionId, topicId, QuestionKind.CHOICE, optionIds, correctOptionId, 0);
        }

        public static GradableQuestion code(long questionId, long topicId, int testCount) {
            return new GradableQuestion(questionId, topicId, QuestionKind.CODE, Set.of(), null, testCount);
        }
    }

    /** What the student sent for one question: an option, or code with its test results. */
    public record Response(Long optionId, String code, Integer testsPassed, Integer testsTotal) {
        public static Response option(long optionId) {
            return new Response(optionId, null, null, null);
        }

        public static Response code(String code, int testsPassed, int testsTotal) {
            return new Response(null, code, testsPassed, testsTotal);
        }
    }

    public record GradedAnswer(long questionId, long topicId, Long selectedOptionId, Long correctOptionId, boolean correct,
                               String code, Integer testsPassed, Integer testsTotal) {
    }

    public record GradeResult(int correctCount, int totalCount, BigDecimal percent, List<GradedAnswer> answers) {
    }

    /** Multiple-choice only: questionId to selected optionId. */
    public GradeResult grade(List<GradableQuestion> questions, Map<Long, Long> answers) {
        Map<Long, Response> responses = null;
        if (answers != null) {
            responses = new java.util.LinkedHashMap<>();
            for (Map.Entry<Long, Long> e : answers.entrySet()) {
                responses.put(e.getKey(), new Response(e.getValue(), null, null, null));
            }
        }
        return gradeResponses(questions, responses);
    }

    /**
     * @param questions the quiz's questions, in display order
     * @param responses questionId to what the student sent
     */
    public GradeResult gradeResponses(List<GradableQuestion> questions, Map<Long, Response> responses) {
        if (questions.isEmpty()) {
            throw ApiException.badRequest(ErrorCodes.INVALID_SUBMISSION, "This quiz has no questions.");
        }
        if (responses == null || responses.isEmpty()) {
            throw ApiException.badRequest(ErrorCodes.INVALID_SUBMISSION, "Answer every question before submitting.");
        }

        Set<Long> quizQuestionIds = new HashSet<>();
        for (GradableQuestion q : questions) {
            quizQuestionIds.add(q.questionId());
        }
        for (Long answeredId : responses.keySet()) {
            if (answeredId == null || !quizQuestionIds.contains(answeredId)) {
                throw ApiException.badRequest(ErrorCodes.INVALID_SUBMISSION,
                        "Question " + answeredId + " does not belong to this quiz.");
            }
        }

        List<GradedAnswer> graded = new ArrayList<>(questions.size());
        int correct = 0;
        int unanswered = 0;
        for (GradableQuestion q : questions) {
            Response r = responses.get(q.questionId());
            if (r == null) {
                unanswered++;
                continue;
            }
            GradedAnswer answer = q.kind() == QuestionKind.CODE ? gradeCode(q, r) : gradeChoice(q, r);
            if (answer.correct()) {
                correct++;
            }
            graded.add(answer);
        }
        if (unanswered > 0) {
            throw ApiException.badRequest(ErrorCodes.INVALID_SUBMISSION,
                    unanswered + (unanswered == 1 ? " question is" : " questions are") + " unanswered. Answer every question before submitting.");
        }

        int total = questions.size();
        return new GradeResult(correct, total, AdaptiveClassifier.percent(correct, total), List.copyOf(graded));
    }

    private static GradedAnswer gradeChoice(GradableQuestion q, Response r) {
        if (r.optionId() == null || r.code() != null) {
            throw ApiException.badRequest(ErrorCodes.INVALID_SUBMISSION, "Question " + q.questionId() + " needs one chosen option.");
        }
        if (!q.optionIds().contains(r.optionId())) {
            throw ApiException.badRequest(ErrorCodes.INVALID_SUBMISSION,
                    "Option " + r.optionId() + " is not a valid answer for question " + q.questionId() + ".");
        }
        boolean ok = r.optionId().equals(q.correctOptionId());
        return new GradedAnswer(q.questionId(), q.topicId(), r.optionId(), q.correctOptionId(), ok, null, null, null);
    }

    private static GradedAnswer gradeCode(GradableQuestion q, Response r) {
        if (r.optionId() != null || r.code() == null) {
            throw ApiException.badRequest(ErrorCodes.INVALID_SUBMISSION, "Question " + q.questionId() + " needs your Python code.");
        }
        if (r.code().length() > MAX_CODE_LENGTH) {
            throw ApiException.badRequest(ErrorCodes.INVALID_SUBMISSION,
                    "The code for question " + q.questionId() + " is too long (at most " + MAX_CODE_LENGTH + " characters).");
        }
        if (r.testsTotal() == null || r.testsPassed() == null || r.testsTotal() != q.testCount()
                || r.testsPassed() < 0 || r.testsPassed() > r.testsTotal()) {
            throw ApiException.badRequest(ErrorCodes.INVALID_SUBMISSION,
                    "Run the tests of question " + q.questionId() + " again before submitting; its results don't match the question.");
        }
        boolean ok = r.testsPassed().intValue() == r.testsTotal().intValue();
        return new GradedAnswer(q.questionId(), q.topicId(), null, null, ok, r.code(), r.testsPassed(), r.testsTotal());
    }
}
