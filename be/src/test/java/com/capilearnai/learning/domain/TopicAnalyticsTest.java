package com.capilearnai.learning.domain;

import com.capilearnai.learning.domain.TopicAnalytics.AnswerFact;
import com.capilearnai.learning.domain.TopicAnalytics.Mastery;
import com.capilearnai.learning.domain.TopicAnalytics.TopicStat;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TopicAnalyticsTest {

    private static List<AnswerFact> answers(long topicId, String name, int module, int correct, int total) {
        List<AnswerFact> facts = new ArrayList<>();
        for (int i = 0; i < total; i++) {
            facts.add(new AnswerFact(topicId, name, module, i < correct));
        }
        return facts;
    }

    @Test
    void aggregatesPerTopic() {
        List<AnswerFact> facts = new ArrayList<>();
        facts.addAll(answers(1, "Strings", 1, 4, 5));
        facts.addAll(answers(2, "Loops", 4, 1, 4));
        List<TopicStat> stats = TopicAnalytics.summarize(facts);

        assertThat(stats).hasSize(2);
        assertThat(stats.get(0).topicName()).isEqualTo("Strings");
        assertThat(stats.get(0).correct()).isEqualTo(4);
        assertThat(stats.get(0).total()).isEqualTo(5);
        assertThat(stats.get(0).percent()).isEqualByComparingTo("80.00");
        assertThat(stats.get(0).mastery()).isEqualTo(Mastery.STRONG);
        assertThat(stats.get(1).mastery()).isEqualTo(Mastery.WEAK);
    }

    @Test
    void weakThresholdIsBelowSixtyPercent() {
        assertThat(TopicAnalytics.mastery(3, 5)).isEqualTo(Mastery.DEVELOPING); // exactly 60%
        assertThat(TopicAnalytics.mastery(2, 5)).isEqualTo(Mastery.WEAK);       // 40%
        assertThat(TopicAnalytics.mastery(59, 100)).isEqualTo(Mastery.WEAK);
        assertThat(TopicAnalytics.mastery(60, 100)).isEqualTo(Mastery.DEVELOPING);
    }

    @Test
    void strongThresholdIsEightyPercent() {
        assertThat(TopicAnalytics.mastery(4, 5)).isEqualTo(Mastery.STRONG);
        assertThat(TopicAnalytics.mastery(79, 100)).isEqualTo(Mastery.DEVELOPING);
    }

    @Test
    void singleAnswerIsNotEnoughEvidence() {
        assertThat(TopicAnalytics.mastery(0, 1)).isEqualTo(Mastery.INSUFFICIENT_DATA);
        List<TopicStat> stats = TopicAnalytics.summarize(answers(7, "Sets", 3, 0, 1));
        assertThat(TopicAnalytics.weakTopics(stats)).isEmpty();
    }

    @Test
    void weakTopicsOrderedWeakestFirst() {
        List<AnswerFact> facts = new ArrayList<>();
        facts.addAll(answers(1, "A", 1, 2, 5));  // 40%
        facts.addAll(answers(2, "B", 1, 0, 3));  // 0%
        facts.addAll(answers(3, "C", 2, 5, 5));  // 100%
        List<TopicStat> weak = TopicAnalytics.weakTopics(TopicAnalytics.summarize(facts));
        assertThat(weak).extracting(TopicStat::topicName).containsExactly("B", "A");
    }
}
