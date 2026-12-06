package com.capilearnai.learning.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Classifies a learner from cumulative quiz performance.
 *
 * <ul>
 *   <li>TOP: 80% or above</li>
 *   <li>AVERAGE: 50% up to (but not including) 80%</li>
 *   <li>SLOW: below 50%</li>
 * </ul>
 *
 * The comparison uses exact integer arithmetic on the correct/total ratio
 * ({@code correct * 100 >= threshold * total}), so there is no floating point
 * drift at the 50% and 80% boundaries.
 *
 * A learner is first classified when every published Module 1 (baseline) quiz has
 * been submitted. After that the tier follows the cumulative score of all submitted quizzes.
 * Pure Java: no framework dependencies.
 */
public final class AdaptiveClassifier {

    public static final int TOP_THRESHOLD_PERCENT = 80;
    public static final int AVERAGE_THRESHOLD_PERCENT = 50;

    /**
     * Classifies a non-empty performance record.
     *
     * @throws IllegalArgumentException when total is not positive or correct is outside [0, total]
     */
    public LearnerTier classify(long correct, long total) {
        validate(correct, total);
        if (correct * 100 >= (long) TOP_THRESHOLD_PERCENT * total) {
            return LearnerTier.TOP;
        }
        if (correct * 100 >= (long) AVERAGE_THRESHOLD_PERCENT * total) {
            return LearnerTier.AVERAGE;
        }
        return LearnerTier.SLOW;
    }

    /**
     * Classifies a learner, returning UNCLASSIFIED until the baseline is complete.
     *
     * @param correct          cumulative correct answers across all submitted quizzes
     * @param total            cumulative answered questions across all submitted quizzes
     * @param baselineComplete whether every published Module 1 quiz has been submitted
     *                         (or the learner was already classified earlier)
     */
    public LearnerTier classify(long correct, long total, boolean baselineComplete) {
        if (!baselineComplete || total == 0) {
            return LearnerTier.UNCLASSIFIED;
        }
        return classify(correct, total);
    }

    /** Percentage rounded half-up to two decimals, for display and storage. Zero when total is 0. */
    public static BigDecimal percent(long correct, long total) {
        if (total == 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        validate(correct, total);
        return BigDecimal.valueOf(correct)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
    }

    private static void validate(long correct, long total) {
        if (total <= 0) {
            throw new IllegalArgumentException("total must be positive, was " + total);
        }
        if (correct < 0 || correct > total) {
            throw new IllegalArgumentException("correct must be between 0 and total, was " + correct + "/" + total);
        }
    }
}
