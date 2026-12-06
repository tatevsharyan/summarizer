package com.example.summarizer.loop;

import java.math.BigDecimal;
import java.util.List;

import com.example.summarizer.rules.Violation;

/**
 * The outcome of a summarization job.
 *
 * @param summary     the passing summary, or the best attempt when none passed
 * @param compliant   whether {@code summary} follows every rule
 * @param violations  the problems of {@code summary}; empty when compliant
 * @param bestAttempt the number of the attempt {@code summary} comes from
 * @param model       the model that wrote it
 * @param attempts    every attempt, in order
 * @param totals       sums over all attempts; {@code durationMs} is the wall-clock time of the job
 * @param interruption why the job stopped before using all its attempts because Claude failed,
 *                     or {@code null} when it ran normally
 */
public record SummaryResult(
        String summary,
        boolean compliant,
        List<Violation> violations,
        int bestAttempt,
        String model,
        List<Attempt> attempts,
        Totals totals,
        String interruption) {

    public SummaryResult {
        violations = List.copyOf(violations);
        attempts = List.copyOf(attempts);
    }

    public record Totals(long inputTokens, long outputTokens, BigDecimal costUsd, long durationMs) {
    }
}
