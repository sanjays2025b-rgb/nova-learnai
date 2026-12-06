package com.capilearnai.ai.domain;

import com.capilearnai.ai.domain.MaterialDigest.Digest;
import com.capilearnai.ai.domain.MaterialDigest.Source;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MaterialDigestTest {

    @Test
    void combinesNonEmptySourcesWithTitles() {
        Digest d = MaterialDigest.of(List.of(new Source("Notes", "Plants make sugar."), new Source("Empty", "  "),
                new Source("Slides", "Chlorophyll absorbs light.")), 1000);
        assertThat(d.sourceCount()).isEqualTo(2);
        assertThat(d.text()).contains("### Notes\nPlants make sugar.").contains("### Slides").doesNotContain("Empty");
        assertThat(d.truncated()).isFalse();
        assertThat(d.isEmpty()).isFalse();
    }

    @Test
    void truncatesLongMaterialButHashesAllOfIt() {
        String longText = "x".repeat(500);
        Digest a = MaterialDigest.of(List.of(new Source("A", longText + "1")), 100);
        Digest b = MaterialDigest.of(List.of(new Source("A", longText + "2")), 100);
        assertThat(a.truncated()).isTrue();
        assertThat(a.text()).endsWith("[... material truncated ...]");
        // A change beyond the truncation point still changes the hash, so personalised notes go stale.
        assertThat(a.hash()).isNotEqualTo(b.hash());
    }

    @Test
    void sameMaterialGivesSameHash() {
        List<Source> sources = List.of(new Source("Notes", "Same text"));
        assertThat(MaterialDigest.of(sources, 50).hash()).isEqualTo(MaterialDigest.of(sources, 50).hash()).hasSize(64);
    }

    @Test
    void noMaterialIsEmpty() {
        assertThat(MaterialDigest.of(List.of(), 100).isEmpty()).isTrue();
    }
}
