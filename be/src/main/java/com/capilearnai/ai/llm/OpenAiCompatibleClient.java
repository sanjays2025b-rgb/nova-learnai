package com.capilearnai.ai.llm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Talks to a hosted AI service with an OpenAI-style API, e.g. Groq (https://api.groq.com/openai/v1).
 * Configure with AI_PROVIDER=openai, OPENAI_BASE_URL, OPENAI_API_KEY (from the environment only, never logged) and
 * OPENAI_MODELS: one or more model ids, best first. Free plans limit tokens per minute and per day for each model,
 * so when one model is busy or used up for now, the next one is tried, and a short wait is retried once.
 */
public class OpenAiCompatibleClient implements LlmClient {

    private static final Logger log = LoggerFactory.getLogger(OpenAiCompatibleClient.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern THINK_BLOCK = Pattern.compile("(?s)<think>.*?</think>");
    private static final Pattern TRY_AGAIN = Pattern.compile("(?i)try again in\\s+(?:(\\d+)m(?!s))?\\s*([\\d.]+)?\\s*(ms|s)?");
    private static final Duration STATUS_CACHE = Duration.ofSeconds(60);
    /** Caps the answer length, so one request stays within a free plan's tokens-per-minute. */
    static final int MAX_ANSWER_TOKENS = 2048;
    static final int MAX_JSON_TOKENS = 4096;

    /** Waits between retries; replaceable in tests. */
    interface Sleeper {
        void sleep(Duration d) throws InterruptedException;
    }

    private final String baseUrl;
    private final String apiKey;
    private final List<String> models;
    private final Duration timeout;
    private final Duration maxRetryWait;
    private final HttpClient http;
    private final Sleeper sleeper;

    private volatile Status cachedStatus;
    private volatile Instant statusAt = Instant.EPOCH;
    private volatile String lastModel;

    public OpenAiCompatibleClient(String baseUrl, String apiKey, List<String> models, int timeoutSeconds, int maxRetrySeconds) {
        this(baseUrl, apiKey, models, timeoutSeconds, maxRetrySeconds,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build(),
                d -> Thread.sleep(d.toMillis()));
    }

    OpenAiCompatibleClient(String baseUrl, String apiKey, List<String> models, int timeoutSeconds, int maxRetrySeconds,
                           HttpClient http, Sleeper sleeper) {
        this.baseUrl = stripSlash(baseUrl == null || baseUrl.isBlank() ? "https://api.groq.com/openai/v1" : baseUrl.trim());
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.models = models == null ? List.of() : models.stream().map(String::trim).filter(m -> !m.isEmpty()).toList();
        this.timeout = Duration.ofSeconds(timeoutSeconds <= 0 ? 300 : timeoutSeconds);
        this.maxRetryWait = Duration.ofSeconds(Math.max(0, maxRetrySeconds));
        this.http = http;
        this.sleeper = sleeper;
    }

    /** "groq" for api.groq.com, otherwise the host name. */
    String providerName() {
        String host = URI.create(baseUrl).getHost();
        if (host == null) {
            return "openai";
        }
        return host.contains("groq.com") ? "groq" : host;
    }

    private String providerLabel() {
        return "groq".equals(providerName()) ? "Groq" : providerName();
    }

    // ------------------------------------------------------------------ status and models

    @Override
    public Status status() {
        if (apiKey.isEmpty()) {
            return new Status(true, false, providerName(), null,
                    "No API key: set OPENAI_API_KEY on the server (for Groq, create one at console.groq.com).");
        }
        if (models.isEmpty()) {
            return new Status(true, false, providerName(), null, "No model chosen: set OPENAI_MODELS on the server.");
        }
        Status cached = cachedStatus;
        if (cached != null && Instant.now().isBefore(statusAt.plus(STATUS_CACHE))) {
            return cached;
        }
        Status fresh;
        try {
            HttpResponse<String> r = http.send(request("/models").GET().timeout(Duration.ofSeconds(15)).build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (r.statusCode() == 200) {
                List<String> available = modelIds(r.body());
                String use = models.stream().filter(available::contains).findFirst().orElse(null);
                fresh = use == null
                        ? new Status(true, false, providerName(), null, "None of the models in OPENAI_MODELS (" + String.join(", ", models)
                                + ") is offered by " + providerLabel() + ". Pick ids from its model list.")
                        : new Status(true, true, providerName(), use, "Connected to " + providerLabel() + ".");
            } else {
                fresh = new Status(true, false, providerName(), null, describeError(r.statusCode(), r.body(), null));
            }
        } catch (IOException e) {
            fresh = new Status(true, false, providerName(), null, providerLabel() + " is not reachable: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Status(true, false, providerName(), null, "Interrupted.");
        }
        if (fresh.available() && !fresh.model().equals(lastModel)) {
            log.info("Using {} model {}", providerLabel(), fresh.model());
            lastModel = fresh.model();
        }
        cachedStatus = fresh;
        statusAt = Instant.now();
        return fresh;
    }

    @Override
    public String modelName() {
        return lastModel;
    }

    @Override
    public List<ModelInfo> installedModels() {
        if (apiKey.isEmpty()) {
            return List.of();
        }
        try {
            HttpResponse<String> r = http.send(request("/models").GET().timeout(Duration.ofSeconds(15)).build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (r.statusCode() != 200) {
                return List.of();
            }
            List<String> ids = new ArrayList<>(models);
            for (String id : modelIds(r.body())) {
                if (!ids.contains(id) && isChatModel(id)) {
                    ids.add(id);
                }
            }
            return ids.stream().map(id -> new ModelInfo(id, 0L, null)).toList();
        } catch (IOException e) {
            return List.of();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return List.of();
        }
    }

    @Override
    public LlmClient withModel(String model) {
        return new OpenAiCompatibleClient(baseUrl, apiKey, List.of(model), (int) timeout.toSeconds(), (int) maxRetryWait.toSeconds(),
                http, sleeper);
    }

    static List<String> modelIds(String body) {
        List<String> ids = new ArrayList<>();
        JsonNode data = JSON.readTree(body).path("data");
        for (JsonNode m : data) {
            if (m.path("id").isString() && m.path("active").asBoolean(true)) {
                ids.add(m.path("id").asString());
            }
        }
        return ids;
    }

    static boolean isChatModel(String id) {
        return !id.toLowerCase(Locale.ROOT).matches(".*(whisper|tts|orpheus|guard|embed|distil|playai).*");
    }

    // ------------------------------------------------------------------ chat

    @Override
    public String chat(List<ChatMessage> messages) throws LlmUnavailableException {
        return complete(messages, false);
    }

    @Override
    public String chatJson(List<ChatMessage> messages) throws LlmUnavailableException {
        return complete(messages, true);
    }

    private String complete(List<ChatMessage> messages, boolean json) throws LlmUnavailableException {
        return withModels((model, extras) -> {
            HttpResponse<String> r = http.send(request("/chat/completions").timeout(timeout)
                            .POST(HttpRequest.BodyPublishers.ofString(body(model, messages, json, false, extras))).build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (r.statusCode() != 200) {
                throw new Rejected(r.statusCode(), r.body(), r.headers().firstValue("retry-after").orElse(null));
            }
            JsonNode content = JSON.readTree(r.body()).path("choices").path(0).path("message").path("content");
            String text = content.isString() ? THINK_BLOCK.matcher(content.asString()).replaceAll("").trim() : "";
            if (text.isEmpty()) {
                throw new LlmUnavailableException("The AI model returned an empty response.");
            }
            return text;
        });
    }

    @Override
    public String chatStream(List<ChatMessage> messages, Consumer<String> onDelta) throws LlmUnavailableException {
        return withModels((model, extras) -> {
            HttpResponse<InputStream> r = http.send(request("/chat/completions").timeout(timeout)
                            .header("Accept", "text/event-stream")
                            .POST(HttpRequest.BodyPublishers.ofString(body(model, messages, false, true, extras))).build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            if (r.statusCode() != 200) {
                String err;
                try (InputStream in = r.body()) {
                    err = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
                throw new Rejected(r.statusCode(), err, r.headers().firstValue("retry-after").orElse(null));
            }
            StringBuilder full = new StringBuilder();
            ThinkFilter filter = new ThinkFilter(text -> {
                full.append(text);
                onDelta.accept(text);
            });
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(r.body(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.startsWith("data:")) {
                        continue;
                    }
                    String data = line.substring(5).trim();
                    if (data.equals("[DONE]")) {
                        break;
                    }
                    JsonNode chunk = JSON.readTree(data);
                    if (chunk.hasNonNull("error")) {
                        throw new LlmUnavailableException("The AI service reported an error: "
                                + chunk.path("error").path("message").asString("unknown error"));
                    }
                    JsonNode delta = chunk.path("choices").path(0).path("delta").path("content");
                    if (delta.isString() && !delta.asString().isEmpty()) {
                        filter.accept(delta.asString());
                    }
                }
            }
            filter.finish();
            if (full.toString().isBlank()) {
                throw new LlmUnavailableException("The AI model returned an empty response.");
            }
            return full.toString().trim();
        });
    }

    String body(String model, List<ChatMessage> messages, boolean json, boolean stream, boolean extras) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        List<Map<String, String>> payload = new ArrayList<>();
        for (ChatMessage m : messages) {
            payload.add(Map.of("role", m.role(), "content", m.content()));
        }
        body.put("messages", payload);
        body.put("temperature", json ? 0.2 : 0.4);
        body.put("max_completion_tokens", json ? MAX_JSON_TOKENS : MAX_ANSWER_TOKENS);
        body.put("stream", stream);
        if (json) {
            body.put("response_format", Map.of("type", "json_object"));
        }
        if (extras) {
            // Keep reasoning models quick and their thinking out of the answer (Groq parameters).
            String m = model.toLowerCase(Locale.ROOT);
            if (m.contains("gpt-oss")) {
                body.put("reasoning_effort", "low");
            } else if (m.contains("qwen3")) {
                body.put("reasoning_format", "hidden");
            }
        }
        return JSON.writeValueAsString(body);
    }

    // ------------------------------------------------------------------ retries and errors

    private interface Attempt {
        String run(String model, boolean extras) throws IOException, InterruptedException, LlmUnavailableException, Rejected;
    }

    /** A non-200 answer from the service. */
    static final class Rejected extends Exception {
        final int status;
        final String body;
        final String retryAfter;

        Rejected(int status, String body, String retryAfter) {
            super("HTTP " + status, null, false, false);
            this.status = status;
            this.body = body == null ? "" : body;
            this.retryAfter = retryAfter;
        }
    }

    private String withModels(Attempt attempt) throws LlmUnavailableException {
        if (apiKey.isEmpty()) {
            throw new LlmUnavailableException("No API key: set OPENAI_API_KEY on the server.");
        }
        if (models.isEmpty()) {
            throw new LlmUnavailableException("No model chosen: set OPENAI_MODELS on the server.");
        }
        Rejected last = null;
        for (String model : models) {
            boolean extras = true;
            boolean waited = false;
            while (true) {
                try {
                    String text = attemptOnce(attempt, model, extras);
                    lastModel = model;
                    return text;
                } catch (Rejected r) {
                    last = r;
                    if (r.status == 400 && extras && r.body.toLowerCase(Locale.ROOT).contains("reasoning")) {
                        extras = false; // this model doesn't take the reasoning settings
                        continue;
                    }
                    if (r.status == 429 && !waited) {
                        Duration wait = retryWait(r.retryAfter, r.body);
                        if (wait != null && wait.compareTo(maxRetryWait) <= 0) {
                            waited = true;
                            sleep(wait.plusMillis(250));
                            continue;
                        }
                    }
                    if (r.status == 429 || r.status == 413 || r.status == 404 || r.status >= 500) {
                        log.info("{} model {} unavailable for this request (HTTP {}); trying the next model", providerLabel(), model, r.status);
                        break; // try the next model
                    }
                    throw new LlmUnavailableException(describeError(r.status, r.body, r.retryAfter));
                }
            }
        }
        throw new LlmUnavailableException(describeError(last.status, last.body, last.retryAfter));
    }

    private String attemptOnce(Attempt attempt, String model, boolean extras) throws Rejected, LlmUnavailableException {
        try {
            return attempt.run(model, extras);
        } catch (HttpTimeoutException e) {
            throw new LlmUnavailableException("The AI service took too long to answer. Try again.", e);
        } catch (IOException e) {
            throw new LlmUnavailableException(providerLabel() + " is not reachable: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmUnavailableException("Interrupted while waiting for the AI service.", e);
        }
    }

    private void sleep(Duration d) throws LlmUnavailableException {
        try {
            sleeper.sleep(d);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmUnavailableException("Interrupted while waiting for the AI service.", e);
        }
    }

    /** From a Retry-After header (seconds) or Groq's "Please try again in 1m2.5s" / "in 450ms". */
    static Duration retryWait(String retryAfter, String body) {
        if (retryAfter != null) {
            try {
                return Duration.ofMillis((long) (Double.parseDouble(retryAfter.trim()) * 1000));
            } catch (NumberFormatException ignored) {
                // an HTTP date; fall through to the message
            }
        }
        Matcher m = TRY_AGAIN.matcher(body == null ? "" : body);
        if (!m.find() || (m.group(1) == null && m.group(2) == null)) {
            return null;
        }
        long minutes = m.group(1) == null ? 0 : Long.parseLong(m.group(1));
        double amount = m.group(2) == null ? 0 : Double.parseDouble(m.group(2));
        long millis = "ms".equals(m.group(3)) ? (long) amount : (long) (amount * 1000);
        return Duration.ofMinutes(minutes).plusMillis(millis);
    }

    String describeError(int status, String body, String retryAfter) {
        String service = providerLabel();
        String detail = errorMessage(body);
        return switch (status) {
            case 401, 403 -> service + " rejected the API key. Check OPENAI_API_KEY on the server.";
            case 413 -> "This request is too long for the free AI plan. Try a shorter question or less course material.";
            case 429 -> {
                Duration wait = retryWait(retryAfter, body);
                String when = wait == null ? "in a few minutes" : wait.toMinutes() >= 1
                        ? "in about " + (wait.toMinutes() + 1) + " minutes" : "in a minute";
                yield "The free AI limit is used up for now. Try again " + when + "."
                        + (detail.toLowerCase(Locale.ROOT).contains("per day") ? " (The daily limit resets every 24 hours.)" : "");
            }
            case 404 -> "The AI model is not available at " + service + ". Check OPENAI_MODELS on the server.";
            default -> status >= 500 ? service + " is having problems right now (HTTP " + status + "). Try again shortly."
                    : service + " refused the request (HTTP " + status + ")" + (detail.isEmpty() ? "." : ": " + detail);
        };
    }

    static String errorMessage(String body) {
        try {
            JsonNode m = JSON.readTree(body).path("error").path("message");
            return m.isString() ? m.asString() : "";
        } catch (RuntimeException e) {
            return "";
        }
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(baseUrl + path))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json");
    }

    private static String stripSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}
