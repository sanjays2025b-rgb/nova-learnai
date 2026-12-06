package com.capilearnai.learning.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdaptiveClassifierTest {

    private final AdaptiveClassifier classifier = new AdaptiveClassifier();

    @Nested
    @DisplayName("80% boundary (TOP vs AVERAGE)")
    class TopBoundary {

        @ParameterizedTest(name = "{0}/{1} -> {2}")
        @CsvSource({
                "80, 100, TOP",       // exactly 80%
                "79, 100, AVERAGE",   // 79%
                "16, 20, TOP",        // exactly 80% (four 5-question baselines)
                "15, 20, AVERAGE",    // 75%
                "4, 5, TOP",          // exactly 80%
                "8000, 10000, TOP",   // exactly 80.00%
                "7999, 10000, AVERAGE", // 79.99%
                "100, 100, TOP"
        })
        void classifiesAroundEighty(long correct, long total, LearnerTier expected) {
            assertThat(classifier.classify(correct, total)).isEqualTo(expected);
        }

        @Test
        @DisplayName("79.999...% is AVERAGE even though it rounds to 80.00 for display")
        void justBelowEightyIsAverage() {
            // 79999/100000 = 79.999% -> displayed 80.00 but must stay AVERAGE
            assertThat(classifier.classify(79_999, 100_000)).isEqualTo(LearnerTier.AVERAGE);
            assertThat(AdaptiveClassifier.percent(79_999, 100_000)).isEqualByComparingTo("80.00");
        }
    }

    @Nested
    @DisplayName("50% boundary (AVERAGE vs SLOW)")
    class AverageBoundary {

        @ParameterizedTest(name = "{0}/{1} -> {2}")
        @CsvSource({
                "50, 100, AVERAGE",   // exactly 50%
                "49, 100, SLOW",      // 49%
                "10, 20, AVERAGE",    // exactly 50%
                "9, 20, SLOW",        // 45%
                "1, 2, AVERAGE",      // exactly 50%
                "5000, 10000, AVERAGE",
                "4999, 10000, SLOW",  // 49.99%
                "0, 20, SLOW"
        })
        void classifiesAroundFifty(long correct, long total, LearnerTier expected) {
            assertThat(classifier.classify(correct, total)).isEqualTo(expected);
        }

        @Test
        void oneThirdIsSlowAndTwoThirdsIsAverage() {
            assertThat(classifier.classify(1, 3)).isEqualTo(LearnerTier.SLOW);
            assertThat(classifier.classify(2, 3)).isEqualTo(LearnerTier.AVERAGE);
        }
    }

    @Nested
    @DisplayName("Baseline gating")
    class BaselineGating {

        @Test
        void unclassifiedUntilEveryPublishedModuleOneQuizIsSubmitted() {
            assertThat(classifier.classify(15, 15, false)).isEqualTo(LearnerTier.UNCLASSIFIED);
            assertThat(classifier.classify(0, 0, false)).isEqualTo(LearnerTier.UNCLASSIFIED);
        }

        @Test
        void classifiedOnceBaselineComplete() {
            assertThat(classifier.classify(16, 20, true)).isEqualTo(LearnerTier.TOP);
            assertThat(classifier.classify(12, 20, true)).isEqualTo(LearnerTier.AVERAGE);
            assertThat(classifier.classify(6, 20, true)).isEqualTo(LearnerTier.SLOW);
        }

        @Test
        @DisplayName("Classification follows cumulative performance after the baseline")
        void reclassifiesOnCumulativeTotals() {
            // Baseline 16/20 = 80% TOP; then 2/8 on a later quiz -> 18/28 = 64.3% AVERAGE
            assertThat(classifier.classify(16, 20, true)).isEqualTo(LearnerTier.TOP);
            assertThat(classifier.classify(18, 28, true)).isEqualTo(LearnerTier.AVERAGE);
            // 30/38 = 78.9% AVERAGE; 34/42 = 80.95% TOP
            assertThat(classifier.classify(30, 38, true)).isEqualTo(LearnerTier.AVERAGE);
            assertThat(classifier.classify(34, 42, true)).isEqualTo(LearnerTier.TOP);
        }
    }

    @Nested
    class InvalidInput {

        @Test
        void rejectsZeroOrNegativeTotal() {
            assertThatThrownBy(() -> classifier.classify(0, 0)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> classifier.classify(0, -5)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void rejectsCorrectOutsideRange() {
            assertThatThrownBy(() -> classifier.classify(6, 5)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> classifier.classify(-1, 5)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    class Percent {

        @Test
        void roundsHalfUpToTwoDecimals() {
            assertThat(AdaptiveClassifier.percent(2, 3)).isEqualTo(new BigDecimal("66.67"));
            assertThat(AdaptiveClassifier.percent(1, 3)).isEqualTo(new BigDecimal("33.33"));
            assertThat(AdaptiveClassifier.percent(1, 8)).isEqualTo(new BigDecimal("12.50"));
        }

        @Test
        void zeroTotalIsZeroPercent() {
            assertThat(AdaptiveClassifier.percent(0, 0)).isEqualTo(new BigDecimal("0.00"));
        }
    }
}
