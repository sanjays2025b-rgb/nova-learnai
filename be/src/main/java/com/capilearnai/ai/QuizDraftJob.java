package com.capilearnai.ai;

import com.capilearnai.ai.domain.AiPrompts;
import com.capilearnai.ai.domain.DraftQuestion;
import com.capilearnai.ai.domain.MaterialDigest.Digest;
import com.capilearnai.ai.llm.LlmUnavailableException;
import com.capilearnai.config.AiExecutorConfig;
import com.capilearnai.course.Question;
import com.capilearnai.course.Quiz;
import com.capilearnai.course.QuizRepository;
import com.capilearnai.course.TopicResolver;
import com.capilearnai.learning.domain.Difficulty;
import com.capilearnai.learning.domain.GenerationState;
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
 * Drafts a teacher quiz with the AI in the background. The quiz starts in GENERATING state,
 * receives the validated questions, and stays a DRAFT for the teacher to review and publish.
 * Failures are recorded on the quiz (generation = FAILED, with the reason) and logged.
 */
@Component
public class QuizDraftJob {

    private static final Logger log = LoggerFactory.getLogger(QuizDraftJob.class);

    private final QuizRepository quizzes;
    private final TopicResolver topics;
    private final MaterialDigestService digests;
    private final AiQuizWriter writer;
    private final TransactionTemplate tx;
    private final TaskExecutor executor;

    public QuizDraftJob(QuizRepository quizzes, TopicResolver topics, MaterialDigestService digests, AiQuizWriter writer,
                        TransactionTemplate tx, @Qualifier(AiExecutorConfig.AI_EXECUTOR) TaskExecutor executor) {
        this.quizzes = quizzes;
        this.topics = topics;
        this.digests = digests;
        this.writer = writer;
        this.tx = tx;
        this.executor = executor;
    }

    /** Schedules the job once the current transaction (which created the quiz) has committed. */
    public void scheduleAfterCommit(Long quizId, int questionCount, String instructions) {
        Runnable job = () -> run(quizId, questionCount, instructions);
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

    record Context(String courseTitle, String moduleTitle, Long moduleId, Digest digest) {
    }

    void run(Long quizId, int questionCount, String instructions) {
        try {
            Context ctx = tx.execute(status -> {
                Quiz quiz = quizzes.findWithCourse(quizId).orElse(null);
                if (quiz == null || quiz.getGeneration() != GenerationState.GENERATING) {
                    return null;
                }
                return new Context(quiz.getModule().getCourse().getTitle(), quiz.getModule().getTitle(),
                        quiz.getModule().getId(), digests.forModule(quiz.getModule().getId()));
            });
            if (ctx == null) {
                return;
            }
            if (ctx.digest().isEmpty()) {
                fail(quizId, "This module has no readable material yet. Add notes or upload a file with text first.");
                return;
            }
            List<DraftQuestion> drafted = writer.write(
                    AiPrompts.teacherQuizUser(ctx.courseTitle(), ctx.moduleTitle(), ctx.digest().text(), questionCount, instructions),
                    questionCount, ctx.moduleTitle(), Difficulty.MEDIUM);
            tx.executeWithoutResult(status -> {
                Quiz quiz = quizzes.findWithCourse(quizId).orElse(null);
                if (quiz == null) {
                    return;
                }
                TopicResolver.Session session = topics.session(quiz.getModule());
                List<Question> built = new ArrayList<>();
                for (DraftQuestion d : drafted) {
                    built.add(new Question(session.resolve(d.topic()), d.prompt(), d.explanation(), d.difficulty(),
                            d.options(), d.correctIndex()));
                }
                quiz.replaceQuestions(built);
                quiz.generationSucceeded();
            });
            log.info("AI drafted {} questions for quiz {}", drafted.size(), quizId);
        } catch (LlmUnavailableException e) {
            log.warn("AI quiz drafting failed for quiz {}: {}", quizId, e.getMessage());
            fail(quizId, e.getMessage());
        } catch (RuntimeException e) {
            log.error("Unexpected error while drafting quiz {}", quizId, e);
            fail(quizId, "Unexpected error while drafting questions. Please try again.");
        }
    }

    private void fail(Long quizId, String message) {
        tx.executeWithoutResult(status -> quizzes.findById(quizId).ifPresent(q -> q.generationFailed(message)));
    }
}
