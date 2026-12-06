package com.capilearnai.ai.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * Combines a module's teacher materials into one text block for the AI, within a size budget,
 * and fingerprints the full content so personalised notes can be refreshed when it changes.
 */
public final class MaterialDigest {

    /** Roughly 4-5k tokens: fits comfortably in a local model's context with room for the answer. */
    public static final int DEFAULT_MAX_CHARS = 18_000;

    public record Source(String title, String text) {
    }

    public record Digest(String text, boolean truncated, int sourceCount, String hash) {
        public boolean isEmpty() {
            return text.isBlank();
        }
    }

    private MaterialDigest() {
    }

    public static Digest of(List<Source> sources, int maxChars) {
        StringBuilder full = new StringBuilder();
        int used = 0;
        for (Source s : sources) {
            String text = s.text() == null ? "" : s.text().strip();
            if (text.isEmpty()) {
                continue;
            }
            full.append("### ").append(s.title()).append("\n").append(text).append("\n\n");
            used++;
        }
        String all = full.toString().strip();
        boolean truncated = all.length() > maxChars;
        String text = truncated ? all.substring(0, maxChars) + "\n[... material truncated ...]" : all;
        return new Digest(text, truncated, used, sha256(all));
    }

    public static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
