package com.capilearnai.ai.llm;

import java.util.function.Consumer;

/**
 * Removes {@code <think>...</think>} reasoning blocks from streamed model output, even when a tag is split
 * across chunks. Text outside the blocks is passed on as soon as it cannot be the start of a tag.
 */
final class ThinkFilter {

    private static final String OPEN = "<think>";
    private static final String CLOSE = "</think>";

    private final Consumer<String> out;
    private final StringBuilder pending = new StringBuilder();
    private boolean inside;

    ThinkFilter(Consumer<String> out) {
        this.out = out;
    }

    void accept(String chunk) {
        pending.append(chunk);
        while (true) {
            if (inside) {
                int end = pending.indexOf(CLOSE);
                if (end < 0) {
                    // Keep only a possible partial closing tag.
                    keepTail(CLOSE.length() - 1);
                    return;
                }
                pending.delete(0, end + CLOSE.length());
                inside = false;
            } else {
                int start = pending.indexOf(OPEN);
                if (start < 0) {
                    int safe = pending.length() - partialPrefix(pending, OPEN);
                    emit(safe);
                    return;
                }
                emit(start);
                pending.delete(0, OPEN.length());
                inside = true;
            }
        }
    }

    /** Emits whatever is left; an unclosed think block is dropped. */
    void finish() {
        if (!inside) {
            emit(pending.length());
        }
        pending.setLength(0);
    }

    private void emit(int length) {
        if (length > 0) {
            out.accept(pending.substring(0, length));
            pending.delete(0, length);
        }
    }

    private void keepTail(int max) {
        if (pending.length() > max) {
            pending.delete(0, pending.length() - max);
        }
    }

    /** Length of the longest suffix of {@code text} that is a proper prefix of {@code tag}. */
    static int partialPrefix(CharSequence text, String tag) {
        int max = Math.min(text.length(), tag.length() - 1);
        for (int n = max; n > 0; n--) {
            boolean match = true;
            for (int i = 0; i < n; i++) {
                if (text.charAt(text.length() - n + i) != tag.charAt(i)) {
                    match = false;
                    break;
                }
            }
            if (match) {
                return n;
            }
        }
        return 0;
    }
}
