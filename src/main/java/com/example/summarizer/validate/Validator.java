package com.example.summarizer.validate;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.example.summarizer.rules.Rule;
import com.example.summarizer.rules.Violation;
import com.example.summarizer.text.SplitText;
import com.example.summarizer.text.TextSplitter;

/** Checks a summary against a list of rules. */
@Component
public class Validator {

    /** Rule name used for the built-in check that a summary is not empty. */
    public static final String NON_EMPTY = "nonEmpty";

    private final TextSplitter splitter;

    public Validator(TextSplitter splitter) {
        this.splitter = splitter;
    }

    /**
     * Splits the summary once and runs every rule on it. An empty summary always fails,
     * even when no rule would catch it (for example a pattern with only a max).
     */
    public ValidationResult validate(String summary, List<? extends Rule> rules) {
        SplitText split = splitter.split(summary);
        List<Violation> violations = new ArrayList<>();
        if (split.isEmpty()) {
            violations.add(new Violation(NON_EMPTY, null, 0, "The summary is empty."));
        }
        for (Rule rule : rules) {
            violations.addAll(rule.check(split));
        }
        return new ValidationResult(violations, split);
    }
}
