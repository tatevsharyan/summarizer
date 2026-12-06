package com.example.summarizer.rules;

import java.util.List;
import java.util.Objects;

import com.example.summarizer.text.SplitText;

/** Limits how many characters the whole summary has, spaces and punctuation included. */
public record TotalCharsRule(Bounds bounds) implements Rule {

    public static final String TYPE = "totalChars";

    public TotalCharsRule {
        Objects.requireNonNull(bounds, "bounds");
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public String describe() {
        return "The whole summary has " + bounds.phrase("character", "characters")
                + " in total, counting spaces and punctuation.";
    }

    @Override
    public List<Violation> check(SplitText summary) {
        int count = summary.totalChars();
        if (bounds.contains(count)) {
            return List.of();
        }
        return List.of(new Violation(TYPE, null, count,
                "The summary has " + Bounds.count(count, "character", "characters")
                        + " in total; " + bounds.expectation(count) + "."));
    }
}
