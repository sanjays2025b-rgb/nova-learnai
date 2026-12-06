package com.capilearnai.learning.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Aggregates answered questions into per-topic mastery and identifies weak topics.
 *
 * A topic needs at least {@link #MIN_EVIDENCE} answered questions before it is
 * judged, so one unlucky answer never labels a topic as weak.
 * STRONG: 80% and above. WEAK: below 60%. DEVELOPING: in between.
 */
public final class TopicAnalytics {

    public static final int MIN_EVIDENCE = 2;
    public static final int STRONG_THRESHOLD_PERCENT = 80;
    public static final int WEAK_THRESHOLD_PERCENT = 60;

    public enum Mastery { STRONG, DEVELOPING, WEAK, INSUFFICIENT_DATA }

    /** One answered question. */
    public record AnswerFact(long topicId, String topicName, int modulePosition, boolean correct) {
    }

    public record TopicStat(long topicId, String topicName, int modulePosition,
                            int correct, int total, BigDecimal percent, Mastery mastery) {
        public boolean weak() {
            return mastery == Mastery.WEAK;
        }
    }

    private TopicAnalytics() {
    }

    /** Per-topic statistics, ordered by module then topic id. */
    public static List<TopicStat> summarize(List<AnswerFact> facts) {
        Map<Long, int[]> counts = new LinkedHashMap<>();
        Map<Long, AnswerFact> meta = new LinkedHashMap<>();
        for (AnswerFact fact : facts) {
            int[] c = counts.computeIfAbsent(fact.topicId(), id -> new int[2]);
            c[1]++;
            if (fact.correct()) {
                c[0]++;
            }
            meta.putIfAbsent(fact.topicId(), fact);
        }
        List<TopicStat> stats = new ArrayList<>();
        for (Map.Entry<Long, int[]> e : counts.entrySet()) {
            AnswerFact m = meta.get(e.getKey());
            int correct = e.getValue()[0];
            int total = e.getValue()[1];
            stats.add(new TopicStat(m.topicId(), m.topicName(), m.modulePosition(), correct, total,
                    AdaptiveClassifier.percent(correct, total), mastery(correct, total)));
        }
        stats.sort(Comparator.comparingInt(TopicStat::modulePosition).thenComparingLong(TopicStat::topicId));
        return stats;
    }

    /** Weak topics, weakest first (lowest accuracy, then most evidence). */
    public static List<TopicStat> weakTopics(List<TopicStat> stats) {
        List<TopicStat> weak = new ArrayList<>();
        for (TopicStat s : stats) {
            if (s.weak()) {
                weak.add(s);
            }
        }
        weak.sort(Comparator.comparing(TopicStat::percent).thenComparing(TopicStat::total, Comparator.reverseOrder()));
        return weak;
    }

    public static Mastery mastery(int correct, int total) {
        if (total < MIN_EVIDENCE) {
            return Mastery.INSUFFICIENT_DATA;
        }
        if ((long) correct * 100 >= (long) STRONG_THRESHOLD_PERCENT * total) {
            return Mastery.STRONG;
        }
        if ((long) correct * 100 < (long) WEAK_THRESHOLD_PERCENT * total) {
            return Mastery.WEAK;
        }
        return Mastery.DEVELOPING;
    }
}
