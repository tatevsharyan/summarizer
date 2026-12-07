package com.example.summarizer.config;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

import com.example.summarizer.pattern.PatternSpec;

/**
 * Everything under {@code summarizer:} in {@code application.yml}. Invalid values stop the
 * application at startup with a message naming the property.
 */
@ConfigurationProperties("summarizer")
public record SummarizerProperties(
        String model,
        Effort effort,
        int maxAttempts,
        int maxAttemptsLimit,
        int maxInputChars,
        DataSize maxFileSize,
        Pricing pricing,
        Map<String, PatternSpec> presets) {

    public SummarizerProperties {
        if (maxFileSize == null || maxFileSize.toBytes() < 1) {
            throw new IllegalArgumentException("summarizer.max-file-size must be set and positive.");
        }
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("summarizer.model must be set.");
        }
        Objects.requireNonNull(effort, "summarizer.effort must be set.");
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("summarizer.max-attempts must be at least 1, was " + maxAttempts + ".");
        }
        if (maxAttemptsLimit < 1) {
            throw new IllegalArgumentException(
                    "summarizer.max-attempts-limit must be at least 1, was " + maxAttemptsLimit + ".");
        }
        if (maxAttempts > maxAttemptsLimit) {
            throw new IllegalArgumentException("summarizer.max-attempts (" + maxAttempts
                    + ") is above summarizer.max-attempts-limit (" + maxAttemptsLimit + ").");
        }
        if (maxInputChars < 1) {
            throw new IllegalArgumentException("summarizer.max-input-chars must be at least 1, was " + maxInputChars + ".");
        }
        Objects.requireNonNull(pricing, "summarizer.pricing must be set.");
        // Sorted, so preset listings are stable.
        presets = presets == null ? Map.of() : Collections.unmodifiableMap(new TreeMap<>(presets));
    }

    /**
     * Prices in USD per million tokens. A request whose input is above
     * {@code longPromptThresholdTokens} is billed at the {@code longPrompt} rate.
     */
    public record Pricing(long longPromptThresholdTokens, Rate standard, Rate longPrompt) {

        public Pricing {
            if (longPromptThresholdTokens < 1) {
                throw new IllegalArgumentException(
                        "summarizer.pricing.long-prompt-threshold-tokens must be at least 1.");
            }
            Objects.requireNonNull(standard, "summarizer.pricing.standard must be set.");
            Objects.requireNonNull(longPrompt, "summarizer.pricing.long-prompt must be set.");
        }

        /** The rate that applies to one request with this many input tokens. */
        public Rate rateFor(long inputTokens) {
            return inputTokens > longPromptThresholdTokens ? longPrompt : standard;
        }
    }

    /** USD per million input and output tokens. */
    public record Rate(BigDecimal input, BigDecimal output) {

        public Rate {
            if (input == null || input.signum() < 0 || output == null || output.signum() < 0) {
                throw new IllegalArgumentException("Prices must be set and not negative.");
            }
        }
    }
}
