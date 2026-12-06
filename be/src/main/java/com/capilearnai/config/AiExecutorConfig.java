package com.capilearnai.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Background executor for AI generation (quiz drafts, personalised modules).
 * {@code app.ai.parallel-jobs} (env AI_PARALLEL_JOBS, default 2) jobs run at once. Ollama serves several requests
 * from one loaded model in parallel (its OLLAMA_NUM_PARALLEL setting), so 2 usually finishes a class's work sooner
 * than 1; on a slow CPU-only machine set 1. The AI check page in the teacher portal measures this.
 */
@Configuration
public class AiExecutorConfig {

    public static final String AI_EXECUTOR = "aiTaskExecutor";

    @Bean(name = AI_EXECUTOR)
    public ThreadPoolTaskExecutor aiTaskExecutor(@Value("${app.ai.parallel-jobs:2}") int parallelJobs) {
        int workers = Math.max(1, Math.min(parallelJobs, 8));
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("ai-job-");
        executor.setCorePoolSize(workers);
        executor.setMaxPoolSize(workers);
        executor.setQueueCapacity(200);
        executor.setWaitForTasksToCompleteOnShutdown(false);
        executor.initialize();
        return executor;
    }

    /** Runs streamed study-assistant replies, one thread per open answer. */
    @Bean(name = "chatTaskExecutor")
    public ThreadPoolTaskExecutor chatTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("ai-chat-");
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(50);
        executor.setWaitForTasksToCompleteOnShutdown(false);
        executor.initialize();
        return executor;
    }
}
