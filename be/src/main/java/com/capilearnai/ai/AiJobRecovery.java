package com.capilearnai.ai;

import com.capilearnai.course.QuizRepository;
import com.capilearnai.learning.domain.GenerationState;
import com.capilearnai.learning.domain.PersonalizationStatus;
import com.capilearnai.learning.persistence.PersonalizedModuleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * AI jobs run in memory. If the server stopped while a job was running, the job is gone;
 * mark such records as failed at startup so teachers and students can simply retry.
 */
@Component
public class AiJobRecovery {

    private static final Logger log = LoggerFactory.getLogger(AiJobRecovery.class);
    static final String INTERRUPTED = "Interrupted because the server restarted. Please try again.";

    private final QuizRepository quizzes;
    private final PersonalizedModuleRepository personalized;

    public AiJobRecovery(QuizRepository quizzes, PersonalizedModuleRepository personalized) {
        this.quizzes = quizzes;
        this.personalized = personalized;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void recover() {
        int drafts = quizzes.failInterruptedGeneration(GenerationState.GENERATING, GenerationState.FAILED, INTERRUPTED);
        int modules = personalized.failInFlight(List.of(PersonalizationStatus.PENDING, PersonalizationStatus.GENERATING),
                PersonalizationStatus.FAILED, INTERRUPTED);
        if (drafts + modules > 0) {
            log.warn("Marked {} quiz drafts and {} personalised modules as interrupted by the restart", drafts, modules);
        }
    }
}
