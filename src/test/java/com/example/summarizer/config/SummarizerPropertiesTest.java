package com.example.summarizer.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.example.summarizer.pattern.BoundsSpec;
import com.example.summarizer.pattern.PresetRegistry;

/** Binding of {@code summarizer.*} and the startup checks, without the real application.yml. */
class SummarizerPropertiesTest {

    @Configuration
    @EnableConfigurationProperties(SummarizerProperties.class)
    @Import(PresetRegistry.class)
    static class Config {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Config.class)
            .withPropertyValues(
                    "summarizer.model=claude-haiku-5-5",
                    "summarizer.effort=low",
                    "summarizer.max-attempts=3",
                    "summarizer.max-attempts-limit=8",
                    "summarizer.max-input-chars=1000",
                    "summarizer.max-file-size=5MB",
                    "summarizer.pricing.long-prompt-threshold-tokens=100000",
                    "summarizer.pricing.standard.input=0.10",
                    "summarizer.pricing.standard.output=0.50",
                    "summarizer.pricing.long-prompt.input=0.50",
                    "summarizer.pricing.long-prompt.output=2.50",
                    "summarizer.presets.short.sentence-count.exact=2",
                    "summarizer.presets.short.words-per-sentence.max=8");

    @Test
    void bindsEveryProperty() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            SummarizerProperties props = context.getBean(SummarizerProperties.class);
            assertThat(props.model()).isEqualTo("claude-haiku-5-5");
            assertThat(props.effort()).isEqualTo(Effort.LOW);
            assertThat(props.maxAttempts()).isEqualTo(3);
            assertThat(props.maxAttemptsLimit()).isEqualTo(8);
            assertThat(props.maxInputChars()).isEqualTo(1000);
            assertThat(props.pricing().standard().input()).isEqualByComparingTo("0.10");
            assertThat(props.pricing().longPrompt().output()).isEqualByComparingTo("2.50");
            assertThat(props.presets().get("short").sentenceCount()).isEqualTo(BoundsSpec.exactly(2));
            assertThat(props.presets().get("short").wordsPerSentence()).isEqualTo(BoundsSpec.atMost(8));
        });
    }

    @Test
    void pricingPicksTheRateByInputSize() {
        runner.run(context -> {
            SummarizerProperties.Pricing pricing = context.getBean(SummarizerProperties.class).pricing();
            assertThat(pricing.rateFor(100_000).input()).isEqualByComparingTo(new BigDecimal("0.10"));
            assertThat(pricing.rateFor(100_001).input()).isEqualByComparingTo(new BigDecimal("0.50"));
        });
    }

    @Test
    void zeroMaxAttemptsStopsStartup() {
        runner.withPropertyValues("summarizer.max-attempts=0").run(context ->
                assertThat(context).getFailure().hasRootCauseMessage(
                        "summarizer.max-attempts must be at least 1, was 0."));
    }

    @Test
    void aDefaultAboveTheLimitStopsStartup() {
        runner.withPropertyValues("summarizer.max-attempts=9").run(context ->
                assertThat(context).getFailure().hasRootCauseMessage(
                        "summarizer.max-attempts (9) is above summarizer.max-attempts-limit (8)."));
    }

    @Test
    void aZeroLimitStopsStartup() {
        runner.withPropertyValues("summarizer.max-attempts-limit=0").run(context ->
                assertThat(context).getFailure().hasRootCauseMessage(
                        "summarizer.max-attempts-limit must be at least 1, was 0."));
    }

    @Test
    void unknownEffortStopsStartup() {
        runner.withPropertyValues("summarizer.effort=extreme").run(context ->
                assertThat(context).hasFailed());
    }

    @Test
    void negativePriceStopsStartup() {
        runner.withPropertyValues("summarizer.pricing.standard.input=-1").run(context ->
                assertThat(context).getFailure().hasRootCauseMessage("Prices must be set and not negative."));
    }

    @Test
    void invalidPresetStopsStartup() {
        runner.withPropertyValues("summarizer.presets.short.words-per-sentence.min=20").run(context ->
                assertThat(context).getFailure().hasRootCauseMessage(
                        "wordsPerSentence: min (20) must not be greater than max (8)."));
    }
}
