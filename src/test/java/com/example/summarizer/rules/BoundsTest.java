package com.example.summarizer.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class BoundsTest {

    @Test
    void containsIsInclusive() {
        Bounds bounds = Bounds.between(3, 5);
        assertThat(bounds.contains(2)).isFalse();
        assertThat(bounds.contains(3)).isTrue();
        assertThat(bounds.contains(5)).isTrue();
        assertThat(bounds.contains(6)).isFalse();
    }

    @Test
    void openEnds() {
        assertThat(Bounds.atMost(10).contains(0)).isTrue();
        assertThat(Bounds.atMost(10).contains(11)).isFalse();
        assertThat(Bounds.atLeast(2).contains(1)).isFalse();
        assertThat(Bounds.atLeast(2).contains(1_000)).isTrue();
    }

    @Test
    void phrases() {
        assertThat(Bounds.exactly(5).phrase("sentence", "sentences")).isEqualTo("exactly 5 sentences");
        assertThat(Bounds.exactly(1).phrase("sentence", "sentences")).isEqualTo("exactly 1 sentence");
        assertThat(Bounds.atMost(10).phrase("word", "words")).isEqualTo("at most 10 words");
        assertThat(Bounds.atLeast(1).phrase("word", "words")).isEqualTo("at least 1 word");
        assertThat(Bounds.between(3, 5).phrase("word", "words")).isEqualTo("between 3 and 5 words");
    }

    @Test
    void expectations() {
        assertThat(Bounds.exactly(5).expectation(6)).isEqualTo("expected exactly 5");
        assertThat(Bounds.atMost(10).expectation(13)).isEqualTo("max is 10");
        assertThat(Bounds.atLeast(4).expectation(2)).isEqualTo("min is 4");
        assertThat(Bounds.between(3, 5).expectation(1)).isEqualTo("expected between 3 and 5");
        assertThat(Bounds.between(3, 5).expectation(9)).isEqualTo("expected between 3 and 5");
    }

    @Test
    void rejectsInvalidRanges() {
        assertThatThrownBy(() -> new Bounds(null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Bounds(-1, 5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Bounds(null, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Bounds(6, 5))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("min (6)");
    }
}
