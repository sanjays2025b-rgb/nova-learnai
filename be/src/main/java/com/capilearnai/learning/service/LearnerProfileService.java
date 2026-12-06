package com.capilearnai.learning.service;

import com.capilearnai.ai.domain.AiPrompts.LearnerProfile;
import com.capilearnai.ai.domain.AiPrompts.Mistake;
import com.capilearnai.ai.domain.AiPrompts.WeakTopic;
import com.capilearnai.course.AnswerOption;
import com.capilearnai.learning.domain.AdaptiveClassifier;
import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.TopicAnalytics;
import com.capilearnai.learning.domain.TopicAnalytics.AnswerFact;
import com.capilearnai.learning.domain.TopicAnalytics.Mastery;
import com.capilearnai.learning.domain.TopicAnalytics.TopicStat;
import com.capilearnai.learning.persistence.AttemptAnswer;
import com.capilearnai.learning.persistence.AttemptAnswerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/** Builds the factual learner profile the AI uses to adapt material. Every value comes from submitted answers. */
@Service
public class LearnerProfileService {

    static final int RECENT_MISTAKES = 6;

    private final AttemptAnswerRepository answers;

    public LearnerProfileService(AttemptAnswerRepository answers) {
        this.answers = answers;
    }

    @Transactional(readOnly = true)
    public LearnerProfile profile(Long enrollmentId, LearnerTier tier) {
        List<AttemptAnswer> all = answers.findByEnrollment(enrollmentId);
        List<AnswerFact> facts = new ArrayList<>(all.size());
        long correct = 0;
        for (AttemptAnswer a : all) {
            var topic = a.getQuestion().getTopic();
            facts.add(new AnswerFact(topic.getId(), topic.getName(), topic.getModule().getPosition(), a.isCorrect()));
            if (a.isCorrect()) {
                correct++;
            }
        }
        List<TopicStat> stats = TopicAnalytics.summarize(facts);
        List<WeakTopic> weak = TopicAnalytics.weakTopics(stats).stream()
                .map(t -> new WeakTopic(t.topicName(), t.correct(), t.total(), t.percent())).toList();
        List<String> strong = stats.stream().filter(t -> t.mastery() == Mastery.STRONG).map(TopicStat::topicName).toList();

        List<Mistake> mistakes = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && mistakes.size() < RECENT_MISTAKES; i--) {
            AttemptAnswer a = all.get(i);
            if (!a.isCorrect()) {
                String right = a.getQuestion().isCode()
                        ? "(coding exercise; their code passed " + a.getTestsPassed() + " of " + a.getTestsTotal() + " tests)"
                        : a.getQuestion().correctOption().map(AnswerOption::getLabel).orElse("");
                mistakes.add(new Mistake(a.getQuestion().getTopic().getName(), a.getQuestion().getPrompt(), right));
            }
        }
        return new LearnerProfile(tier, AdaptiveClassifier.percent(correct, all.size()), correct, all.size(), weak, strong, mistakes);
    }
}
