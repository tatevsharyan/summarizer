package com.example.summarizer.pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.example.summarizer.rules.Bounds;
import com.example.summarizer.rules.Rule;
import com.example.summarizer.rules.SentenceCountRule;
import com.example.summarizer.rules.TotalCharsRule;
import com.example.summarizer.rules.TotalWordsRule;
import com.example.summarizer.rules.WordsPerSentenceRule;

class PatternSpecTest {

    @Test
    void buildsRulesInAFixedOrderWhateverTheSpecOrder() {
        PatternSpec spec = new PatternSpec(
                BoundsSpec.exactly(5), BoundsSpec.atMost(10), BoundsSpec.between(20, 60), BoundsSpec.atMost(400));

        assertThat(spec.toPattern().rules()).containsExactly(
                new SentenceCountRule(Bounds.exactly(5)),
                new WordsPerSentenceRule(Bounds.atMost(10)),
                new TotalWordsRule(Bounds.between(20, 60)),
                new TotalCharsRule(Bounds.atMost(400)));
    }

    @Test
    void describesEachRuleForThePrompt() {
        PatternSpec spec = new PatternSpec(BoundsSpec.exactly(5), BoundsSpec.atMost(10), null, null);

        assertThat(spec.toPattern().describe()).containsExactly(
                "The summary has exactly 5 sentences.",
                "Each sentence has at most 10 words.");
    }

    @Test
    void overrideReplacesOnlyTheRuleTypesItSets() {
        PatternSpec preset = new PatternSpec(BoundsSpec.exactly(5), BoundsSpec.atMost(10), null, null);
        PatternSpec inline = new PatternSpec(null, BoundsSpec.atMost(8), null, BoundsSpec.atMost(300));

        assertThat(preset.overriddenBy(inline)).isEqualTo(
                new PatternSpec(BoundsSpec.exactly(5), BoundsSpec.atMost(8), null, BoundsSpec.atMost(300)));
        assertThat(preset.overriddenBy(null)).isSameAs(preset);
    }

    @Test
    void emptiness() {
        assertThat(PatternSpec.EMPTY.isEmpty()).isTrue();
        assertThat(new PatternSpec(null, null, null, BoundsSpec.atMost(1)).isEmpty()).isFalse();
    }

    @Test
    void exactTogetherWithMinOrMaxIsRejectedNamingTheRule() {
        PatternSpec spec = new PatternSpec(new BoundsSpec(5, null, 6), null, null, null);

        assertThatThrownBy(spec::toPattern)
                .isInstanceOf(InvalidPatternException.class)
                .hasMessage("sentenceCount: use either exact or min/max, not both.");
    }

    @Test
    void invalidBoundsAreRejectedNamingTheRule() {
        assertThatThrownBy(() -> new PatternSpec(null, BoundsSpec.between(12, 10), null, null).toPattern())
                .isInstanceOf(InvalidPatternException.class)
                .hasMessage("wordsPerSentence: min (12) must not be greater than max (10).");

        assertThatThrownBy(() -> new PatternSpec(null, null, new BoundsSpec(null, null, null), null).toPattern())
                .isInstanceOf(InvalidPatternException.class)
                .hasMessage("totalWords: Set at least one of min, max or exact.");
    }

    @Test
    void ruleTypesMatchTheSpecFieldNames() {
        // The REST/CLI field names and Rule.type() must agree, since violations report type().
        Rule[] rules = new PatternSpec(BoundsSpec.atMost(1), BoundsSpec.atMost(1), BoundsSpec.atMost(1),
                BoundsSpec.atMost(1)).toPattern().rules().toArray(Rule[]::new);
        assertThat(rules).extracting(Rule::type)
                .containsExactly("sentenceCount", "wordsPerSentence", "totalWords", "totalChars");
    }
}
