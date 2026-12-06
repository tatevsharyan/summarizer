package com.example.summarizer.loop;

import java.math.BigDecimal;
import java.util.List;

import com.example.summarizer.rules.Violation;

/**
 * One try by Claude and what the checker said about it.
 *
 * @param number     1-based attempt number
 * @param summary    Claude's summary, trimmed, exactly as it was checked
 * @param violations what the checker found; empty when the attempt passed
 * @param costUsd    cost of this request, at the rate for its input size
 * @param durationMs time from sending the request to having the checker's verdict
 */
public record Attempt(
        int number,
        String summary,
        List<Violation> violations,
        long inputTokens,
        long outputTokens,
        BigDecimal costUsd,
        long durationMs) {

    public Attempt {
        violations = List.copyOf(violations);
    }

    public boolean compliant() {
        return violations.isEmpty();
    }
}
