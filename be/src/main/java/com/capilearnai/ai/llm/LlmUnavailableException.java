package com.capilearnai.ai.llm;

/** The language model could not produce an answer (disabled, unreachable, timed out, or returned nothing). */
public class LlmUnavailableException extends Exception {

    private static final long serialVersionUID = 1L;

    public LlmUnavailableException(String message) {
        super(message);
    }

    public LlmUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
