package com.example.summarizer.rules;

/**
 * An inclusive range for a count. Either end may be open ({@code null}), but not both.
 * An exact count is a range whose min equals its max.
 */
public record Bounds(Integer min, Integer max) {

    public Bounds {
        if (min == null && max == null) {
            throw new IllegalArgumentException("Set at least one of min, max or exact.");
        }
        if (min != null && min < 0) {
            throw new IllegalArgumentException("min must not be negative, was " + min + ".");
        }
        if (max != null && max < 1) {
            throw new IllegalArgumentException("max must be at least 1, was " + max + ".");
        }
        if (min != null && max != null && min > max) {
            throw new IllegalArgumentException(
                    "min (" + min + ") must not be greater than max (" + max + ").");
        }
    }

    public static Bounds exactly(int n) {
        return new Bounds(n, n);
    }

    public static Bounds atMost(int max) {
        return new Bounds(null, max);
    }

    public static Bounds atLeast(int min) {
        return new Bounds(min, null);
    }

    public static Bounds between(int min, int max) {
        return new Bounds(min, max);
    }

    public boolean isExact() {
        return min != null && min.equals(max);
    }

    public boolean contains(int value) {
        return (min == null || value >= min) && (max == null || value <= max);
    }

    /** E.g. "exactly 5 sentences", "at most 1 word", "between 3 and 5 sentences". */
    public String phrase(String singular, String plural) {
        if (isExact()) {
            return "exactly " + count(min, singular, plural);
        }
        if (min != null && max != null) {
            return "between " + min + " and " + count(max, singular, plural);
        }
        if (max != null) {
            return "at most " + count(max, singular, plural);
        }
        return "at least " + count(min, singular, plural);
    }

    /**
     * What a value outside the range was expected to be, for feedback: "max is 10",
     * "min is 3", "expected exactly 5", "expected between 3 and 5".
     */
    public String expectation(int actual) {
        if (isExact()) {
            return "expected exactly " + min;
        }
        if (max != null && actual > max) {
            return min == null ? "max is " + max : "expected between " + min + " and " + max;
        }
        return max == null ? "min is " + min : "expected between " + min + " and " + max;
    }

    static String count(int n, String singular, String plural) {
        return n + " " + (n == 1 ? singular : plural);
    }
}
