package com.capilearnai.config;

import com.capilearnai.ai.llm.LlmClient;
import com.capilearnai.ai.llm.OllamaClient;
import com.capilearnai.ai.llm.OpenAiCompatibleClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Arrays;

/**
 * Chooses the AI backend: AI_PROVIDER=ollama (a local Ollama server, the default), openai or groq (a hosted
 * service with an OpenAI-style API, configured with OPENAI_BASE_URL, OPENAI_API_KEY and OPENAI_MODELS), or none.
 */
@Configuration
public class LlmConfig {

    private static final Logger log = LoggerFactory.getLogger(LlmConfig.class);

    @Bean
    public LlmClient llmClient(AppProperties properties,
                               @Value("${app.ai.openai.base-url:https://api.groq.com/openai/v1}") String baseUrl,
                               @Value("${app.ai.openai.api-key:}") String apiKey,
                               @Value("${app.ai.openai.models:openai/gpt-oss-120b,qwen/qwen3.8-27b}") String models,
                               @Value("${app.ai.openai.max-retry-seconds:20}") int maxRetrySeconds) {
        AppProperties.Ai ai = properties.ai();
        if (ai != null && ai.hosted()) {
            log.info("AI: hosted service at {} with models {}{}", baseUrl, models, apiKey.isBlank() ? " (no API key set yet)" : "");
            return new OpenAiCompatibleClient(baseUrl, apiKey, Arrays.asList(models.split(",")), ai.timeoutSeconds(), maxRetrySeconds);
        }
        return new OllamaClient(properties);
    }
}
