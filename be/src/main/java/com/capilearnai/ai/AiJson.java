package com.capilearnai.ai;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Parses JSON returned by a language model, tolerating Markdown code fences around it. */
public final class AiJson {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private AiJson() {
    }

    /** @return a Map or List, or null when the text is not valid JSON */
    public static Object parse(String text) {
        if (text == null) {
            return null;
        }
        String json = stripFences(text.strip());
        try {
            return MAPPER.readValue(json, Object.class);
        } catch (JacksonException e) {
            return null;
        }
    }

    static String stripFences(String text) {
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            int lastFence = text.lastIndexOf("```");
            if (firstNewline > 0 && lastFence > firstNewline) {
                return text.substring(firstNewline + 1, lastFence).strip();
            }
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start > 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return text;
    }
}
