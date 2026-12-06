package com.example.summarizer.rules;

import java.util.List;
import java.util.Objects;

import com.example.summarizer.text.SplitText;

/** Limits how many sentences the summary has. */
public record SentenceCountRule(Bounds bounds) implements Rule {

    public static final String TYPE = "sentenceCount";

    public SentenceCountRule {
        Objects.requireNonNull(bounds, "bounds");
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public String describe() {
        return "The summary has " + bounds.phrase("sentence", "sentences") + ".";
    }

    @Override
    public List<Violation> check(SplitText summary) {
        int count = summary.sentenceCount();
        if (bounds.contains(count)) {
            return List.of();
        }
        return List.of(new Violation(TYPE, null, count,
                "The summary has " + Bounds.count(count, "sentence", "sentences")
                        + "; " + bounds.expectation(count) + "."));
    }
}
