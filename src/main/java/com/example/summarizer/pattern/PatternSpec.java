package com.example.summarizer.pattern;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;

import com.example.summarizer.rules.Rule;
import com.example.summarizer.rules.SentenceCountRule;
import com.example.summarizer.rules.TotalCharsRule;
import com.example.summarizer.rules.TotalWordsRule;
import com.example.summarizer.rules.WordsPerSentenceRule;

/**
 * A pattern as written in config or a request: one optional entry per rule type. Used for
 * presets in {@code application.yml} and for inline rules in REST and CLI requests.
 */
@JsonInclude(JsonInclude.Include.NON_NULL) // presets list only the limits they set
public record PatternSpec(
        BoundsSpec sentenceCount,
        BoundsSpec wordsPerSentence,
        BoundsSpec totalWords,
        BoundsSpec totalChars) {

    public static final PatternSpec EMPTY = new PatternSpec(null, null, null, null);

    @JsonIgnore // a helper, not a field of the JSON
    public boolean isEmpty() {
        return sentenceCount == null && wordsPerSentence == null && totalWords == null && totalChars == null;
    }

    /** This spec with every rule type that {@code override} sets replaced by its value. */
    public PatternSpec overriddenBy(PatternSpec override) {
        if (override == null) {
            return this;
        }
        return new PatternSpec(
                pick(override.sentenceCount, sentenceCount),
                pick(override.wordsPerSentence, wordsPerSentence),
                pick(override.totalWords, totalWords),
                pick(override.totalChars, totalChars));
    }

    /**
     * Turns the spec into rules, always in the same order, so the prompt built from them is
     * stable.
     *
     * @throws InvalidPatternException when a rule's limits are invalid
     */
    public Pattern toPattern() {
        List<Rule> rules = new ArrayList<>();
        if (sentenceCount != null) {
            rules.add(new SentenceCountRule(sentenceCount.toBounds(SentenceCountRule.TYPE)));
        }
        if (wordsPerSentence != null) {
            rules.add(new WordsPerSentenceRule(wordsPerSentence.toBounds(WordsPerSentenceRule.TYPE)));
        }
        if (totalWords != null) {
            rules.add(new TotalWordsRule(totalWords.toBounds(TotalWordsRule.TYPE)));
        }
        if (totalChars != null) {
            rules.add(new TotalCharsRule(totalChars.toBounds(TotalCharsRule.TYPE)));
        }
        return new Pattern(rules);
    }

    private static BoundsSpec pick(BoundsSpec preferred, BoundsSpec fallback) {
        return preferred != null ? preferred : fallback;
    }
}
