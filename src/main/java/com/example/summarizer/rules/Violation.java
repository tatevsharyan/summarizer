package com.example.summarizer.rules;

/**
 * One way a summary breaks a rule.
 *
 * @param rule     the rule type that failed, e.g. {@code wordsPerSentence}
 * @param sentence the 1-based sentence it concerns, or {@code null} for the whole summary
 * @param actual   the value that was found (a count of sentences, words or characters)
 * @param message  a plain-English explanation, sent to Claude as-is
 */
public record Violation(String rule, Integer sentence, int actual, String message) {
}
