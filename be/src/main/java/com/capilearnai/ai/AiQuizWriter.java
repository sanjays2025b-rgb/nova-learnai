package com.capilearnai.ai;

import com.capilearnai.ai.domain.DraftQuestion;
import com.capilearnai.ai.domain.QuizDraftParser;
import com.capilearnai.ai.llm.LlmClient;
import com.capilearnai.ai.llm.LlmClient.ChatMessage;
import com.capilearnai.ai.llm.LlmUnavailableException;
import com.capilearnai.learning.domain.Difficulty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.HashSet;

/**
 * Asks the language model for multiple-choice questions and validates the answer.
 * If the model returns too few usable questions it is asked once more for the remainder.
 */
@Component
public class AiQuizWriter {

    private static final Logger log = LoggerFactory.getLogger(AiQuizWriter.class);
    static final int ATTEMPTS = 2;

    private final LlmClient llm;
    private final SecureRandom random = new SecureRandom();

    public AiQuizWriter(LlmClient llm) {
        this.llm = llm;
    }

    /**
     * @return between 1 and {@code count} validated questions
     * @throws LlmUnavailableException when the model is unreachable or produced nothing usable
     */
    public List<DraftQuestion> write(String userPrompt, int count, String fallbackTopic, Difficulty defaultDifficulty)
            throws LlmUnavailableException {
        return write(llm, userPrompt, count, fallbackTopic, defaultDifficulty);
    }

    /** Same, with a specific client (e.g. one model, for the AI check). */
    public List<DraftQuestion> write(LlmClient llm, String userPrompt, int count, String fallbackTopic, Difficulty defaultDifficulty)
            throws LlmUnavailableException {
        List<DraftQuestion> collected = new ArrayList<>();
        Set<String> prompts = new HashSet<>();
        int rejectedTotal = 0;
        for (int attempt = 1; attempt <= ATTEMPTS && collected.size() < count; attempt++) {
            int missing = count - collected.size();
            String prompt = attempt == 1 ? userPrompt
                    : userPrompt + "\n\nWrite " + missing + " more questions, different from these: "
                      + String.join(" | ", collected.stream().map(DraftQuestion::prompt).toList());
            String reply = llm.chatJson(List.of(
                    new ChatMessage("system", com.capilearnai.ai.domain.AiPrompts.quizSystem()),
                    new ChatMessage("user", prompt)));
            Object json = AiJson.parse(reply);
            if (json == null) {
                log.warn("AI quiz reply was not valid JSON (attempt {}), {} chars", attempt, reply.length());
                continue;
            }
            QuizDraftParser.Result result = QuizDraftParser.parse(json, missing, fallbackTopic, defaultDifficulty, random);
            rejectedTotal += result.rejected();
            for (DraftQuestion q : result.questions()) {
                if (prompts.add(q.prompt().toLowerCase(Locale.ROOT)) && collected.size() < count) {
                    collected.add(q);
                }
            }
        }
        if (rejectedTotal > 0) {
            log.info("Discarded {} malformed AI questions", rejectedTotal);
        }
        if (collected.isEmpty()) {
            throw new LlmUnavailableException("The AI model did not produce any valid questions. Try again or write the questions yourself.");
        }
        return collected;
    }
}
