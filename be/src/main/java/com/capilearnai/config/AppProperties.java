package com.capilearnai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Application settings bound from application.properties / environment variables.
 * No secrets have defaults: JWT_SECRET and DB_PASSWORD come from the environment.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(Jwt jwt, Cors cors, Ai ai) {

    /**
     * @param secret            HMAC secret, at least 32 bytes. If blank, a random key is generated at startup
     *                          (tokens then stop working after a restart; a warning is logged).
     * @param expirationMinutes token lifetime
     */
    public record Jwt(String secret, long expirationMinutes) {
    }

    public record Cors(List<String> allowedOrigins) {
    }

    /**
     * @param provider       "ollama" for a local Ollama server, "openai" (or "groq") for a hosted OpenAI-style service,
     *                       or "none" to use grounded answers only
     * @param baseUrl        Ollama base URL, e.g. http://localhost:11434
     * @param model          model name or prefix, e.g. "qwen3" (matches qwen3:8b if that is what is installed)
     * @param timeoutSeconds request timeout for generation
     */
    public record Ai(String provider, String baseUrl, String model, int timeoutSeconds) {
        public boolean enabled() {
            return provider != null && provider.equalsIgnoreCase("ollama");
        }

        /** A hosted service with an OpenAI-style API (e.g. Groq): AI_PROVIDER=openai (or groq). */
        public boolean hosted() {
            return provider != null && (provider.equalsIgnoreCase("openai") || provider.equalsIgnoreCase("groq"));
        }
    }
}
