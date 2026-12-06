package com.capilearnai.ai.llm;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ThinkFilterTest {

    private static String run(List<String> chunks) {
        StringBuilder out = new StringBuilder();
        ThinkFilter f = new ThinkFilter(out::append);
        chunks.forEach(f::accept);
        f.finish();
        return out.toString();
    }

    @Test
    void passesPlainTextThrough() {
        assertThat(run(List.of("Hello ", "world"))).isEqualTo("Hello world");
    }

    @Test
    void removesThinkBlocks() {
        assertThat(run(List.of("<think>secret</think>Answer"))).isEqualTo("Answer");
        assertThat(run(List.of("A<think>x</think>B<think>y</think>C"))).isEqualTo("ABC");
    }

    @Test
    void handlesTagsSplitAcrossChunks() {
        assertThat(run(List.of("Hi <th", "ink>hidden", " still</thi", "nk> there"))).isEqualTo("Hi  there");
        assertThat(run(List.of("<", "t", "h", "i", "n", "k", ">", "x", "<", "/", "think", ">", "ok"))).isEqualTo("ok");
    }

    @Test
    void lessThanSignsThatAreNotTagsStay() {
        assertThat(run(List.of("if a <", " b then <b>bold</b>"))).isEqualTo("if a < b then <b>bold</b>");
        assertThat(run(List.of("x <th"))).isEqualTo("x <th");
    }

    @Test
    void unclosedThinkBlockIsDropped() {
        assertThat(run(List.of("Answer <think>never closed"))).isEqualTo("Answer ");
    }

    @Test
    void emitsTextAsSoonAsItIsSafe() {
        StringBuilder out = new StringBuilder();
        ThinkFilter f = new ThinkFilter(out::append);
        f.accept("Hello wor");
        assertThat(out.toString()).isEqualTo("Hello wor");
        f.accept("ld <");
        assertThat(out.toString()).isEqualTo("Hello world ");
    }
}
