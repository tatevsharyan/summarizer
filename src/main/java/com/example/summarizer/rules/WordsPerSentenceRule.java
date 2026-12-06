package com.example.summarizer.rules;

import java.util.List;
import java.util.Objects;

import com.example.summarizer.text.Sentence;
import com.example.summarizer.text.SplitText;

/** Limits how many words every sentence has. Reports each sentence that breaks it. */
public record WordsPerSentenceRule(Bounds bounds) implements Rule {

    public static final String TYPE = "wordsPerSentence";

    public WordsPerSentenceRule {
        Objects.requireNonNull(bounds, "bounds");
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public String describe() {
        return "Each sentence has " + bounds.phrase("word", "words") + ".";
    }

    @Override
    public List<Violation> check(SplitText summary) {
        return summary.sentences().stream()
                .filter(sentence -> !bounds.contains(sentence.wordCount()))
                .map(this::violation)
                .toList();
    }

    private Violation violation(Sentence sentence) {
        int count = sentence.wordCount();
        return new Violation(TYPE, sentence.number(), count,
                "Sentence " + sentence.number() + " has " + Bounds.count(count, "word", "words")
                        + "; " + bounds.expectation(count) + ": \"" + sentence.text() + "\"");
    }
}
