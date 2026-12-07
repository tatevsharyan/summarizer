package com.example.summarizer.pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import com.example.summarizer.config.Effort;
import com.example.summarizer.config.SummarizerProperties;
import com.example.summarizer.config.SummarizerProperties.Pricing;
import com.example.summarizer.config.SummarizerProperties.Rate;

class PatternResolverTest {

    static SummarizerProperties propertiesWith(Map<String, PatternSpec> presets) {
        Rate rate = new Rate(BigDecimal.ONE, BigDecimal.ONE);
        return new SummarizerProperties("claude-haiku-5-5", Effort.MEDIUM, 5, 10, 1000, DataSize.ofMegabytes(20),
                new Pricing(100_000, rate, rate), presets);
    }

    private final PresetRegistry registry = new PresetRegistry(propertiesWith(Map.of(
            "five-short", new PatternSpec(BoundsSpec.exactly(5), BoundsSpec.atMost(10), null, null),
            "tweet", new PatternSpec(null, null, null, BoundsSpec.atMost(280)))));

    private final PatternResolver resolver = new PatternResolver(registry);

    @Test
    void presetOnly() {
        assertThat(resolver.resolve("five-short", null).describe()).containsExactly(
                "The summary has exactly 5 sentences.",
                "Each sentence has at most 10 words.");
    }

    @Test
    void presetNameIsTrimmed() {
        assertThat(resolver.resolve("  tweet ", null).rules()).hasSize(1);
    }

    @Test
    void inlineOnly() {
        PatternSpec inline = new PatternSpec(null, null, BoundsSpec.atMost(30), null);
        assertThat(resolver.resolve(null, inline).describe())
                .containsExactly("The whole summary has at most 30 words in total.");
        assertThat(resolver.resolve("", inline).rules()).hasSize(1);
    }

    @Test
    void inlineOverridesThePresetRuleOfTheSameTypeAndKeepsTheRest() {
        PatternSpec inline = new PatternSpec(BoundsSpec.exactly(3), null, null, BoundsSpec.atMost(200));

        assertThat(resolver.resolve("five-short", inline).describe()).containsExactly(
                "The summary has exactly 3 sentences.",
                "Each sentence has at most 10 words.",
                "The whole summary has at most 200 characters in total, counting spaces and punctuation.");
    }

    @Test
    void unknownPresetListsTheKnownOnes() {
        assertThatThrownBy(() -> resolver.resolve("haiku", null))
                .isInstanceOf(UnknownPresetException.class)
                .hasMessage("Unknown preset \"haiku\". Known presets: five-short, tweet.");
    }

    @Test
    void noRulesAtAllIsAnError() {
        assertThatThrownBy(() -> resolver.resolve(null, null))
                .isInstanceOf(InvalidPatternException.class)
                .hasMessage("No rules given. Choose a preset (five-short, tweet) or set at least one rule.");
        assertThatThrownBy(() -> resolver.resolve(" ", PatternSpec.EMPTY))
                .isInstanceOf(InvalidPatternException.class);
    }

    @Test
    void invalidInlineRuleIsAnError() {
        PatternSpec inline = new PatternSpec(null, BoundsSpec.atMost(0), null, null);
        assertThatThrownBy(() -> resolver.resolve("five-short", inline))
                .isInstanceOf(InvalidPatternException.class)
                .hasMessageStartingWith("wordsPerSentence:");
    }

    @Test
    void registryRejectsAnInvalidOrEmptyPresetAtStartup() {
        assertThatThrownBy(() -> new PresetRegistry(propertiesWith(Map.of(
                "broken", new PatternSpec(BoundsSpec.between(5, 2), null, null, null)))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Preset \"broken\" is invalid: sentenceCount:");

        assertThatThrownBy(() -> new PresetRegistry(propertiesWith(Map.of("empty", PatternSpec.EMPTY))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Preset \"empty\" has no rules.");
    }
}
