package com.capilearnai.ai.llm;

import java.util.List;
import java.util.function.Consumer;

/** A chat-completion backend. Implementations must throw {@link LlmUnavailableException} on any failure. */
public interface LlmClient {

    record ChatMessage(String role, String content) {
    }

    record Status(boolean enabled, boolean available, String provider, String model, String detail) {
    }

    /** Checks connectivity and resolves the model to use. Never throws. */
    Status status();

    /** @return the assistant's reply text (Markdown or plain text) */
    String chat(List<ChatMessage> messages) throws LlmUnavailableException;

    /**
     * Like {@link #chat} but hands the reply to {@code onDelta} piece by piece as it is generated.
     * An exception thrown by {@code onDelta} stops generation and is rethrown.
     *
     * @return the complete reply
     */
    default String chatStream(List<ChatMessage> messages, Consumer<String> onDelta) throws LlmUnavailableException {
        String full = chat(messages);
        onDelta.accept(full);
        return full;
    }

    /** Asks for a JSON object reply. @return the raw JSON text */
    String chatJson(List<ChatMessage> messages) throws LlmUnavailableException;

    /** Name of the model used for the last successful status check, if known. */
    String modelName();

    /** An installed model, for the AI check page. {@code sizeBytes} and {@code parameterSize} may be unknown. */
    record ModelInfo(String name, long sizeBytes, String parameterSize) {
    }

    /** Models the backend can use. Empty when unknown or unavailable. */
    default List<ModelInfo> installedModels() {
        return List.of();
    }

    /** The same backend, but always using {@code model} (for comparing models). */
    default LlmClient withModel(String model) {
        throw new UnsupportedOperationException("This AI backend can't switch models.");
    }
}
