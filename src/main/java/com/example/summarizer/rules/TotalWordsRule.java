package com.example.summarizer.rules;

import java.util.List;
import java.util.Objects;

import com.example.summarizer.text.SplitText;

/** Limits how many words the whole summary has. */
public record TotalWordsRule(Bounds bounds) implements Rule {

    public static final String TYPE = "totalWords";

    public TotalWordsRule {
        Objects.requireNonNull(bounds, "bounds");
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public String describe() {
        return "The whole summary has " + bounds.phrase("word", "words") + " in total.";
    }

    @Override
    public List<Violation> check(SplitText summary) {
        int count = summary.totalWords();
        if (bounds.contains(count)) {
            return List.of();
        }
        return List.of(new Violation(TYPE, null, count,
                "The summary has " + Bounds.count(count, "word", "words")
                        + " in total; " + bounds.expectation(count) + "."));
    }
}
