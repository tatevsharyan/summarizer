package com.example.summarizer.loop;

import java.util.Objects;

import com.example.summarizer.pattern.Pattern;

/**
 * One summarization job.
 *
 * @param text        the text to summarize
 * @param pattern     the rules the summary must follow
 * @param maxAttempts overrides {@code summarizer.max-attempts}; {@code null} for the default
 * @param model       overrides {@code summarizer.model}; {@code null} or blank for the default
 */
public record SummaryRequest(String text, Pattern pattern, Integer maxAttempts, String model) {

    public SummaryRequest {
        Objects.requireNonNull(pattern, "pattern");
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("There is no text to summarize.");
        }
        if (maxAttempts != null && maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be at least 1, was " + maxAttempts + ".");
        }
    }

    public static SummaryRequest of(String text, Pattern pattern) {
        return new SummaryRequest(text, pattern, null, null);
    }
}
