package com.capilearnai.assistant;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Sends the chat's named events either as Server-Sent Events ({@code text/event-stream}) or as newline-delimited JSON
 * ({@code application/x-ndjson}, one {@code {"event": ..., "data": ...}} object per line). NDJSON exists because some
 * proxies, including Cloudflare quick tunnels, hold back event streams until they end; plain chunked responses pass
 * through as they are written. A failed send means the browser went away (for example, the student pressed Stop).
 */
final class ChatStream {

    static final MediaType NDJSON = MediaType.parseMediaType("application/x-ndjson");

    /** The client disconnected; generation should stop. */
    static final class ClientGone extends RuntimeException {
        ClientGone(Throwable cause) {
            super("Client disconnected", cause, false, false);
        }
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ResponseBodyEmitter emitter;
    private final boolean ndjson;

    private ChatStream(ResponseBodyEmitter emitter, boolean ndjson) {
        this.emitter = emitter;
        this.ndjson = ndjson;
    }

    /** NDJSON when the client lists it in Accept, otherwise Server-Sent Events. */
    static ChatStream forAccept(String accept, long timeoutMs) {
        boolean ndjson = accept != null && accept.toLowerCase().contains(NDJSON.toString());
        return new ChatStream(ndjson ? new ResponseBodyEmitter(timeoutMs) : new SseEmitter(timeoutMs), ndjson);
    }

    ResponseEntity<ResponseBodyEmitter> response() {
        return ResponseEntity.ok()
                .contentType(ndjson ? NDJSON : MediaType.TEXT_EVENT_STREAM)
                .cacheControl(CacheControl.noStore().noTransform())
                .header("X-Accel-Buffering", "no")
                .body(emitter);
    }

    synchronized void event(String name, Object data) {
        try {
            if (ndjson) {
                Map<String, Object> line = new LinkedHashMap<>();
                line.put("event", name);
                line.put("data", data);
                emitter.send(JSON.writeValueAsString(line) + "\n", NDJSON);
            } else {
                ((SseEmitter) emitter).send(SseEmitter.event().name(name).data(JSON.writeValueAsString(data), MediaType.TEXT_PLAIN));
            }
        } catch (IOException | IllegalStateException e) {
            throw new ClientGone(e);
        }
    }

    void complete() {
        try {
            emitter.complete();
        } catch (IllegalStateException ignored) {
            // already completed or timed out
        }
    }
}
