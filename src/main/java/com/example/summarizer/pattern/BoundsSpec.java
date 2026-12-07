package com.example.summarizer.pattern;

import com.fasterxml.jackson.annotation.JsonInclude;

import com.example.summarizer.rules.Bounds;

/**
 * Limits for one rule as written in config or a request: either {@code exact}, or
 * {@code min} and/or {@code max}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL) // presets list only the limits they set
public record BoundsSpec(Integer exact, Integer min, Integer max) {

    public static BoundsSpec exactly(int n) {
        return new BoundsSpec(n, null, null);
    }

    public static BoundsSpec atMost(int max) {
        return new BoundsSpec(null, null, max);
    }

    public static BoundsSpec atLeast(int min) {
        return new BoundsSpec(null, min, null);
    }

    public static BoundsSpec between(int min, int max) {
        return new BoundsSpec(null, min, max);
    }

    /**
     * @param ruleType used to prefix error messages, e.g. "wordsPerSentence: ..."
     * @throws InvalidPatternException when the limits are missing or contradict each other
     */
    Bounds toBounds(String ruleType) {
        if (exact != null && (min != null || max != null)) {
            throw new InvalidPatternException(ruleType + ": use either exact or min/max, not both.");
        }
        try {
            return exact != null ? Bounds.exactly(exact) : new Bounds(min, max);
        } catch (IllegalArgumentException e) {
            throw new InvalidPatternException(ruleType + ": " + e.getMessage());
        }
    }
}
