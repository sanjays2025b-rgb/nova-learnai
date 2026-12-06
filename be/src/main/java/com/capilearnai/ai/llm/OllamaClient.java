package com.capilearnai.ai.llm;

import com.capilearnai.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Talks to a local Ollama server (https://ollama.com) over its REST API.
 * Runs entirely on the user's machine: no API key, and no student data leaves the computer.
 * Configure with AI_PROVIDER=ollama, OLLAMA_BASE_URL and OLLAMA_MODEL. Created by {@link com.capilearnai.config.LlmConfig}.
 */
public class OllamaClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(OllamaClient.class);
    private static final Pattern THINK_BLOCK = Pattern.compile("(?s)<think>.*?</think>");
    private static final Duration MODEL_CACHE = Duration.ofSeconds(60);
    private static final JsonMapper STREAM_MAPPER = JsonMapper.builder().build();
    /** Context window requested from Ollama; course material plus the answer must fit. */
    static final int CONTEXT_TOKENS = 16_384;
    static final String KEEP_ALIVE = "30m";

    private final AppProperties.Ai config;
    private final RestClient http;
    private volatile String resolvedModel;
    private volatile Instant resolvedAt = Instant.EPOCH;

    private final String baseUrl;
    /** Set only on copies made by {@link #withModel}: always use this model. */
    private final String fixedModel;

    public OllamaClient(AppProperties properties) {
        this.config = properties.ai();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        int timeout = config == null || config.timeoutSeconds() <= 0 ? 300 : config.timeoutSeconds();
        factory.setReadTimeout(Duration.ofSeconds(timeout));
        this.baseUrl = config == null || config.baseUrl() == null ? "http://localhost:11434" : config.baseUrl();
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.fixedModel = null;
    }

    private OllamaClient(OllamaClient base, String model) {
        this.config = base.config;
        this.http = base.http;
        this.baseUrl = base.baseUrl;
        this.fixedModel = model;
    }

    @Override
    public LlmClient withModel(String model) {
        return new OllamaClient(this, model);
    }

    @Override
    public List<ModelInfo> installedModels() {
        if (config == null || !config.enabled()) {
            return List.of();
        }
        try {
            return modelInfos(http.get().uri("/api/tags").retrieve().body(Map.class));
        } catch (RestClientException e) {
            return List.of();
        }
    }

    static List<ModelInfo> modelInfos(Map<?, ?> tags) {
        List<ModelInfo> list = new ArrayList<>();
        if (tags != null && tags.get("models") instanceof List<?> models) {
            for (Object m : models) {
                if (m instanceof Map<?, ?> model && model.get("name") instanceof String name) {
                    long size = model.get("size") instanceof Number n ? n.longValue() : 0L;
                    String params = model.get("details") instanceof Map<?, ?> d && d.get("parameter_size") instanceof String ps ? ps : null;
                    list.add(new ModelInfo(name, size, params));
                }
            }
        }
        return list;
    }

    @Override
    public Status status() {
        if (config == null || !config.enabled()) {
            return new Status(false, false, "none", null,
                    "AI is disabled (AI_PROVIDER is not 'ollama').");
        }
        try {
            String model = resolveModel();
            return new Status(true, true, "ollama", model, "Connected to Ollama.");
        } catch (LlmUnavailableException e) {
            return new Status(true, false, "ollama", null, e.getMessage());
        }
    }

    @Override
    public String modelName() {
        return resolvedModel;
    }

    @Override
    public String chat(List<ChatMessage> messages) throws LlmUnavailableException {
        return send(messages, false);
    }

    @Override
    public String chatJson(List<ChatMessage> messages) throws LlmUnavailableException {
        return send(messages, true);
    }

    @Override
    public String chatStream(List<ChatMessage> messages, Consumer<String> onDelta) throws LlmUnavailableException {
        Map<String, Object> body = requestBody(messages, false, true);
        StringBuilder full = new StringBuilder();
        ThinkFilter filter = new ThinkFilter(text -> {
            full.append(text);
            onDelta.accept(text);
        });
        try {
            http.post().uri("/api/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .exchange((request, response) -> {
                        if (response.getStatusCode().isError()) {
                            throw new StreamFailure(new LlmUnavailableException("The AI model returned HTTP " + response.getStatusCode().value() + "."));
                        }
                        try (BufferedReader reader = new BufferedReader(
                                new InputStreamReader(response.getBody(), StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = reader.readLine()) != null) {
                                if (line.isBlank()) {
                                    continue;
                                }
                                JsonNode chunk = STREAM_MAPPER.readTree(line);
                                if (chunk.hasNonNull("error")) {
                                    throw new StreamFailure(new LlmUnavailableException("The AI model reported an error: " + chunk.get("error").asString()));
                                }
                                JsonNode content = chunk.path("message").path("content");
                                if (content.isString() && !content.asString().isEmpty()) {
                                    filter.accept(content.asString());
                                }
                                if (chunk.path("done").asBoolean(false)) {
                                    break;
                                }
                            }
                        }
                        filter.finish();
                        return null;
                    });
        } catch (StreamFailure e) {
            resolvedAt = Instant.EPOCH;
            throw e.failure;
        } catch (ResourceAccessException e) {
            resolvedAt = Instant.EPOCH;
            throw unreachable(e);
        } catch (RestClientException e) {
            resolvedAt = Instant.EPOCH;
            throw new LlmUnavailableException("Could not get an answer from the AI model: " + rootMessage(e), e);
        }
        if (full.toString().isBlank()) {
            throw new LlmUnavailableException("The AI model returned an empty response.");
        }
        return full.toString().trim();
    }

    private Map<String, Object> requestBody(List<ChatMessage> messages, boolean json, boolean stream)
            throws LlmUnavailableException {
        if (config == null || !config.enabled()) {
            throw new LlmUnavailableException("AI is disabled (AI_PROVIDER is not 'ollama').");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", resolveModel());
        List<Map<String, String>> payload = new ArrayList<>();
        for (ChatMessage m : messages) {
            payload.add(Map.of("role", m.role(), "content", m.content()));
        }
        body.put("messages", payload);
        body.put("stream", stream);
        body.put("think", false);
        // Keep the model in memory between requests; reloading it is often the slowest part.
        body.put("keep_alive", KEEP_ALIVE);
        if (json) {
            body.put("format", "json");
        }
        body.put("options", Map.of("temperature", json ? 0.2 : 0.4, "num_ctx", CONTEXT_TOKENS));
        return body;
    }

    private LlmUnavailableException unreachable(ResourceAccessException e) {
        String cause = rootMessage(e);
        if (cause != null && cause.toLowerCase().contains("timed out")) {
            return new LlmUnavailableException("The AI model took too long to answer. Try again, or use a smaller model.", e);
        }
        return new LlmUnavailableException("Ollama is not reachable at " + baseUrl
                + ". Start the Ollama app and try again. (" + cause + ")", e);
    }

    private String send(List<ChatMessage> messages, boolean json) throws LlmUnavailableException {
        Map<String, Object> body = requestBody(messages, json, false);
        String model = String.valueOf(body.get("model"));
        long started = System.nanoTime();
        try {
            Map<?, ?> response = http.post().uri("/api/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(Map.class);
            String text = extractContent(response)
                    .orElseThrow(() -> new LlmUnavailableException("The AI model returned an empty response."));
            log.debug("Ollama {} answered in {} ms", model, (System.nanoTime() - started) / 1_000_000);
            return text;
        } catch (ResourceAccessException e) {
            resolvedAt = Instant.EPOCH; // re-check the model on the next call
            throw unreachable(e);
        } catch (RestClientException e) {
            resolvedAt = Instant.EPOCH;
            throw new LlmUnavailableException("Could not get an answer from the AI model: " + rootMessage(e), e);
        }
    }

    /** Resolves the configured model name against installed models, e.g. "qwen3" -> "qwen3:8b". Cached for 60s. */
    String resolveModel() throws LlmUnavailableException {
        if (fixedModel != null) {
            return fixedModel;
        }
        if (resolvedModel != null && Instant.now().isBefore(resolvedAt.plus(MODEL_CACHE))) {
            return resolvedModel;
        }
        Map<?, ?> tags;
        try {
            tags = http.get().uri("/api/tags").retrieve().body(Map.class);
        } catch (RestClientException e) {
            throw new LlmUnavailableException("Ollama is not reachable at " + baseUrl + ". Start the Ollama app and try again.", e);
        }
        List<String> installed = installedModels(tags);
        String wanted = config.model() == null ? "" : config.model().trim();
        String match = pickModel(wanted, installed).orElseThrow(() -> new LlmUnavailableException(
                installed.isEmpty()
                        ? "Ollama has no models installed. Run: ollama pull " + (wanted.isEmpty() ? "qwen3" : wanted)
                        : "Model '" + wanted + "' is not installed in Ollama. Installed: " + String.join(", ", installed)));
        if (!match.equals(resolvedModel)) {
            log.info("Using Ollama model {}", match);
        }
        resolvedModel = match;
        resolvedAt = Instant.now();
        return match;
    }

    static List<String> installedModels(Map<?, ?> tags) {
        List<String> names = new ArrayList<>();
        if (tags != null && tags.get("models") instanceof List<?> models) {
            for (Object m : models) {
                if (m instanceof Map<?, ?> model && model.get("name") instanceof String name) {
                    names.add(name);
                }
            }
        }
        return names;
    }

    static Optional<String> pickModel(String wanted, List<String> installed) {
        if (installed.isEmpty()) {
            return Optional.empty();
        }
        if (wanted.isEmpty()) {
            return Optional.of(installed.get(0));
        }
        for (String name : installed) {
            if (name.equals(wanted) || name.equals(wanted + ":latest")) {
                return Optional.of(name);
            }
        }
        for (String name : installed) {
            if (name.startsWith(wanted + ":")) {
                return Optional.of(name);
            }
        }
        return Optional.empty();
    }

    static Optional<String> extractContent(Map<?, ?> response) {
        if (response == null || !(response.get("message") instanceof Map<?, ?> message)) {
            return Optional.empty();
        }
        if (!(message.get("content") instanceof String content)) {
            return Optional.empty();
        }
        String cleaned = THINK_BLOCK.matcher(content).replaceAll("").trim();
        return cleaned.isEmpty() ? Optional.empty() : Optional.of(cleaned);
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }

    /** Carries a model failure out of the streaming callback, which may only throw unchecked exceptions. */
    private static final class StreamFailure extends RuntimeException {
        final LlmUnavailableException failure;

        StreamFailure(LlmUnavailableException failure) {
            super(failure.getMessage(), failure, false, false);
            this.failure = failure;
        }
    }
}
