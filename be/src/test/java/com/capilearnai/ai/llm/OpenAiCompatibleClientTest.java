package com.capilearnai.ai.llm;

import com.capilearnai.ai.llm.LlmClient.ChatMessage;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class OpenAiCompatibleClientTest {

    /** What the fake service answers: status, body and optional retry-after for a request body. */
    record Reply(int status, String body, String retryAfter, boolean stream) {
        static Reply ok(String body) {
            return new Reply(200, body, null, false);
        }
    }

    private HttpServer server;
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final List<String> auth = new CopyOnWriteArrayList<>();
    private final List<Duration> sleeps = new ArrayList<>();
    private volatile Function<String, Reply> chat = b -> Reply.ok("{}");
    private volatile String modelsBody = """
            {"data":[{"id":"openai/gpt-oss-120b","active":true},{"id":"qwen/qwen3.8-27b","active":true},
                     {"id":"whisper-large-v3","active":true},{"id":"old-model","active":false}]}""";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/models", ex -> {
            auth.add(ex.getRequestHeaders().getFirst("Authorization"));
            send(ex, 200, modelsBody, null, "application/json");
        });
        server.createContext("/v1/chat/completions", ex -> {
            auth.add(ex.getRequestHeaders().getFirst("Authorization"));
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(body);
            Reply r = chat.apply(body);
            send(ex, r.status(), r.body(), r.retryAfter(), r.stream() ? "text/event-stream" : "application/json");
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static void send(HttpExchange ex, int status, String body, String retryAfter, String type) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", type);
        if (retryAfter != null) {
            ex.getResponseHeaders().add("retry-after", retryAfter);
        }
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    private OpenAiCompatibleClient client(String key, String... models) {
        return new OpenAiCompatibleClient("http://127.0.0.1:" + server.getAddress().getPort() + "/v1/", key, List.of(models), 30, 20,
                HttpClient.newHttpClient(), sleeps::add);
    }

    private static final List<ChatMessage> HELLO = List.of(new ChatMessage("system", "Be brief."), new ChatMessage("user", "Hi"));

    private static String answer(String text) {
        return JsonMapper.builder().build().writeValueAsString(
                java.util.Map.of("choices", List.of(java.util.Map.of("message", java.util.Map.of("role", "assistant", "content", text)))));
    }

    @Test
    void statusPicksTheFirstConfiguredModelTheServiceOffers() {
        OpenAiCompatibleClient c = client("gsk_test", "missing/model", "qwen/qwen3.8-27b");
        LlmClient.Status s = c.status();
        assertThat(s.available()).isTrue();
        assertThat(s.model()).isEqualTo("qwen/qwen3.8-27b");
        assertThat(auth).containsOnly("Bearer gsk_test");
        assertThat(c.installedModels()).extracting(LlmClient.ModelInfo::name)
                .containsExactly("missing/model", "qwen/qwen3.8-27b", "openai/gpt-oss-120b"); // no speech or inactive models
    }

    @Test
    void withoutAKeyItSaysWhatToSetAndSendsNothing() {
        OpenAiCompatibleClient c = client(" ", "openai/gpt-oss-120b");
        assertThat(c.status().available()).isFalse();
        assertThat(c.status().detail()).contains("OPENAI_API_KEY");
        LlmUnavailableException e = catchThrowableOfType(LlmUnavailableException.class, () -> c.chat(HELLO));
        assertThat(e).hasMessageContaining("OPENAI_API_KEY");
        assertThat(requests).isEmpty();
    }

    @Test
    void chatSendsAnOpenAiStyleRequestAndStripsThinking() throws Exception {
        chat = b -> Reply.ok(answer("<think>let me see</think>Hello there."));
        String text = client("k", "openai/gpt-oss-120b").chat(HELLO);
        assertThat(text).isEqualTo("Hello there.");
        String body = requests.get(0);
        assertThat(body).contains("\"model\":\"openai/gpt-oss-120b\"").contains("\"role\":\"system\"")
                .contains("\"max_completion_tokens\":2048").contains("\"reasoning_effort\":\"low\"")
                .contains("\"stream\":false").doesNotContain("response_format");
    }

    @Test
    void jsonModeAsksForAJsonObject() throws Exception {
        chat = b -> Reply.ok(answer("{\"questions\":[]}"));
        assertThat(client("k", "qwen/qwen3.8-27b").chatJson(HELLO)).isEqualTo("{\"questions\":[]}");
        assertThat(requests.get(0)).contains("\"response_format\":{\"type\":\"json_object\"}")
                .contains("\"reasoning_format\":\"hidden\"").contains("\"max_completion_tokens\":4096");
    }

    @Test
    void streamingPassesTextAsItArrives() throws Exception {
        chat = b -> new Reply(200, """
                data: {"choices":[{"delta":{"role":"assistant"}}]}

                data: {"choices":[{"delta":{"content":"<think>hmm"}}]}

                data: {"choices":[{"delta":{"content":"</think>Photo"}}]}

                data: {"choices":[{"delta":{"content":"synthesis!"}}]}

                data: [DONE]

                """, null, true);
        List<String> deltas = new ArrayList<>();
        String full = client("k", "openai/gpt-oss-120b").chatStream(HELLO, deltas::add);
        assertThat(full).isEqualTo("Photosynthesis!");
        assertThat(String.join("", deltas)).isEqualTo("Photosynthesis!");
        assertThat(requests.get(0)).contains("\"stream\":true");
    }

    @Test
    void aShortBusySignalIsWaitedOutOnce() throws Exception {
        List<Integer> calls = new ArrayList<>();
        chat = b -> {
            calls.add(1);
            return calls.size() == 1
                    ? new Reply(429, "{\"error\":{\"message\":\"Rate limit reached on tokens per minute. Please try again in 2.5s.\"}}", null, false)
                    : Reply.ok(answer("Done"));
        };
        assertThat(client("k", "openai/gpt-oss-120b").chat(HELLO)).isEqualTo("Done");
        assertThat(sleeps).containsExactly(Duration.ofMillis(2750));
    }

    @Test
    void whenAModelIsUsedUpTheNextModelAnswers() throws Exception {
        chat = b -> b.contains("gpt-oss")
                ? new Reply(429, "{\"error\":{\"message\":\"Rate limit reached on tokens per day (TPD). Please try again in 12m3s.\"}}", null, false)
                : Reply.ok(answer("From the second model"));
        OpenAiCompatibleClient c = client("k", "openai/gpt-oss-120b", "qwen/qwen3.8-27b");
        assertThat(c.chat(HELLO)).isEqualTo("From the second model");
        assertThat(c.modelName()).isEqualTo("qwen/qwen3.8-27b");
        assertThat(sleeps).isEmpty(); // 12 minutes is too long to wait
    }

    @Test
    void whenEveryModelIsUsedUpTheMessageSaysWhenToTryAgain() {
        chat = b -> new Reply(429, "{\"error\":{\"message\":\"Rate limit reached on tokens per day (TPD). Please try again in 12m3s.\"}}", null, false);
        LlmUnavailableException e = catchThrowableOfType(LlmUnavailableException.class,
                () -> client("k", "openai/gpt-oss-120b", "qwen/qwen3.8-27b").chat(HELLO));
        assertThat(e).hasMessage("The free AI limit is used up for now. Try again in about 13 minutes. (The daily limit resets every 24 hours.)");
        assertThat(requests).hasSize(2);
    }

    @Test
    void aRejectedKeyIsReportedPlainlyWithoutTryingOtherModels() {
        chat = b -> new Reply(401, "{\"error\":{\"message\":\"Invalid API Key\"}}", null, false);
        LlmUnavailableException e = catchThrowableOfType(LlmUnavailableException.class,
                () -> client("bad", "openai/gpt-oss-120b", "qwen/qwen3.8-27b").chat(HELLO));
        assertThat(e).hasMessage("Groq rejected the API key. Check OPENAI_API_KEY on the server.".replace("Groq", "127.0.0.1"));
        assertThat(requests).hasSize(1);
    }

    @Test
    void aModelThatRejectsTheReasoningSettingIsAskedAgainWithout() throws Exception {
        chat = b -> b.contains("reasoning_")
                ? new Reply(400, "{\"error\":{\"message\":\"reasoning_format is not supported with this model\"}}", null, false)
                : Reply.ok(answer("Plain"));
        assertThat(client("k", "qwen/qwen3.8-27b").chat(HELLO)).isEqualTo("Plain");
        assertThat(requests).hasSize(2);
    }

    @Test
    void retryWaitReadsHeadersAndGroqMessages() {
        assertThat(OpenAiCompatibleClient.retryWait("7", "")).isEqualTo(Duration.ofSeconds(7));
        assertThat(OpenAiCompatibleClient.retryWait(null, "Please try again in 1m2.5s.")).isEqualTo(Duration.ofMillis(62_500));
        assertThat(OpenAiCompatibleClient.retryWait(null, "Please try again in 450ms.")).isEqualTo(Duration.ofMillis(450));
        assertThat(OpenAiCompatibleClient.retryWait(null, "no hint")).isNull();
    }

    @Test
    void groqIsNamedInMessages() {
        OpenAiCompatibleClient groq = new OpenAiCompatibleClient("https://api.groq.com/openai/v1", "k", List.of("m"), 30, 20);
        assertThat(groq.providerName()).isEqualTo("groq");
        assertThat(groq.describeError(401, "", null)).startsWith("Groq rejected the API key");
    }
}
