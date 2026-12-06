package com.capilearnai.ai;

import com.capilearnai.ai.domain.AiPrompts;
import com.capilearnai.ai.domain.AiPrompts.LearnerProfile;
import com.capilearnai.ai.domain.AiPrompts.SpecialQuizSpec;
import com.capilearnai.ai.domain.DraftQuestion;
import com.capilearnai.ai.domain.MaterialDigest.Digest;
import com.capilearnai.ai.llm.LlmClient;
import com.capilearnai.ai.llm.LlmClient.ChatMessage;
import com.capilearnai.ai.llm.LlmUnavailableException;
import com.capilearnai.config.AiExecutorConfig;
import com.capilearnai.course.CourseModule;
import com.capilearnai.course.Question;
import com.capilearnai.course.Quiz;
import com.capilearnai.course.QuizRepository;
import com.capilearnai.course.TopicResolver;
import com.capilearnai.learning.domain.LearnerTier;
import com.capilearnai.learning.domain.PersonalizationStatus;
import com.capilearnai.learning.persistence.Enrollment;
import com.capilearnai.learning.persistence.PersonalizedModule;
import com.capilearnai.learning.persistence.PersonalizedModuleRepository;
import com.capilearnai.learning.persistence.QuizAttemptRepository;
import com.capilearnai.learning.service.LearnerProfileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds one student's personalised version of a module in the background:
 * 1. rewrites the teacher's material for the student's level and weak topics;
 * 2. creates the student's special quiz(zes) for the module;
 * 3. replaces any of the student's unsubmitted special quizzes for that module.
 * The language model call happens outside any database transaction.
 */
@Component
public class PersonalizationJob {

    private static final Logger log = LoggerFactory.getLogger(PersonalizationJob.class);

    private final PersonalizedModuleRepository personalized;
    private final QuizRepository quizzes;
    private final QuizAttemptRepository attempts;
    private final TopicResolver topics;
    private final MaterialDigestService digests;
    private final LearnerProfileService profiles;
    private final AiQuizWriter quizWriter;
    private final LlmClient llm;
    private final TransactionTemplate tx;
    private final TaskExecutor executor;

    public PersonalizationJob(PersonalizedModuleRepository personalized, QuizRepository quizzes, QuizAttemptRepository attempts,
                              TopicResolver topics, MaterialDigestService digests, LearnerProfileService profiles,
                              AiQuizWriter quizWriter, LlmClient llm, TransactionTemplate tx,
                              @Qualifier(AiExecutorConfig.AI_EXECUTOR) TaskExecutor executor) {
        this.personalized = personalized;
        this.quizzes = quizzes;
        this.attempts = attempts;
        this.topics = topics;
        this.digests = digests;
        this.profiles = profiles;
        this.quizWriter = quizWriter;
        this.llm = llm;
        this.tx = tx;
        this.executor = executor;
    }

    public void scheduleAfterCommit(Long personalizedId) {
        Runnable job = () -> run(personalizedId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    executor.execute(job);
                }
            });
        } else {
            executor.execute(job);
        }
    }

    record Context(String courseTitle, String moduleTitle, int modulePosition, LearnerTier tier, Digest digest,
                   LearnerProfile profile) {
    }

    void run(Long personalizedId) {
        Context ctx;
        try {
            ctx = tx.execute(status -> {
                PersonalizedModule p = personalized.findForGeneration(personalizedId).orElse(null);
                if (p == null || p.getStatus() != PersonalizationStatus.PENDING) {
                    return null;
                }
                p.markGenerating();
                CourseModule module = p.getModule();
                return new Context(p.getEnrollment().getCourse().getTitle(), module.getTitle(), module.getPosition(),
                        p.getTier(), digests.forModule(module.getId()), profiles.profile(p.getEnrollment().getId(), p.getTier()));
            });
        } catch (RuntimeException e) {
            log.error("Could not start personalisation {}", personalizedId, e);
            fail(personalizedId, "Unexpected error while preparing your module. Please try again.");
            return;
        }
        if (ctx == null) {
            return;
        }
        if (ctx.digest().isEmpty()) {
            fail(personalizedId, "Your teacher hasn't added readable material to this module yet.");
            return;
        }

        String notes;
        try {
            notes = llm.chat(List.of(
                    new ChatMessage("system", AiPrompts.personalizationSystem(ctx.tier())),
                    new ChatMessage("user", AiPrompts.personalizationUser(ctx.courseTitle(), ctx.moduleTitle(),
                            ctx.digest().text(), ctx.profile()))));
        } catch (LlmUnavailableException e) {
            log.warn("Personalisation {} failed: {}", personalizedId, e.getMessage());
            fail(personalizedId, e.getMessage());
            return;
        }

        List<GeneratedQuiz> generated = new ArrayList<>();
        String warning = null;
        for (SpecialQuizSpec spec : AiPrompts.specialQuizPlan(ctx.tier())) {
            try {
                List<DraftQuestion> questions = quizWriter.write(
                        AiPrompts.specialQuizUser(ctx.moduleTitle(), ctx.digest().text(), spec, ctx.profile()),
                        spec.questionCount(), ctx.moduleTitle(), spec.difficulty());
                generated.add(new GeneratedQuiz(spec.title() + " (Module " + ctx.modulePosition() + ")", questions));
            } catch (LlmUnavailableException e) {
                log.warn("Special quiz for personalisation {} failed: {}", personalizedId, e.getMessage());
                warning = "Your notes are ready, but the special quiz couldn't be created (" + e.getMessage() + "). Use Refresh to try again.";
            }
        }

        String finalWarning = warning;
        try {
            tx.executeWithoutResult(status -> save(personalizedId, notes, generated, finalWarning));
            log.info("Personalised module ready: personalisation {} ({} special quizzes)", personalizedId, generated.size());
        } catch (RuntimeException e) {
            log.error("Could not save personalisation {}", personalizedId, e);
            fail(personalizedId, "Unexpected error while saving your module. Please try again.");
        }
    }

    record GeneratedQuiz(String title, List<DraftQuestion> questions) {
    }

    private void save(Long personalizedId, String notes, List<GeneratedQuiz> generated, String warning) {
        PersonalizedModule p = personalized.findForGeneration(personalizedId).orElse(null);
        if (p == null) {
            return;
        }
        Enrollment enrollment = p.getEnrollment();
        CourseModule module = p.getModule();
        if (!generated.isEmpty()) {
            for (Quiz old : quizzes.findSpecialByEnrollmentAndModule(enrollment.getId(), module.getId())) {
                if (!attempts.existsByQuizId(old.getId())) {
                    quizzes.delete(old);
                }
            }
            quizzes.flush();
            int position = quizzes.maxSpecialPosition(enrollment.getId(), module.getId());
            TopicResolver.Session session = topics.session(module);
            for (GeneratedQuiz g : generated) {
                Quiz quiz = Quiz.special(module, enrollment, g.title(), ++position);
                List<Question> built = new ArrayList<>();
                for (DraftQuestion d : g.questions()) {
                    built.add(new Question(session.resolve(d.topic()), d.prompt(), d.explanation(), d.difficulty(),
                            d.options(), d.correctIndex()));
                }
                quiz.replaceQuestions(built);
                quizzes.save(quiz);
            }
        }
        if (warning == null) {
            p.markReady(notes, llm.modelName());
        } else {
            p.markReadyWithWarning(notes, llm.modelName(), warning);
        }
    }

    private void fail(Long personalizedId, String message) {
        try {
            tx.executeWithoutResult(status -> personalized.findById(personalizedId).ifPresent(p -> p.markFailed(message)));
        } catch (RuntimeException e) {
            log.error("Could not record failure for personalisation {}", personalizedId, e);
        }
    }
}
