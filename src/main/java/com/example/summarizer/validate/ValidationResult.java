package com.example.summarizer.validate;

import java.util.List;

import com.example.summarizer.rules.Violation;
import com.example.summarizer.text.SplitText;

/**
 * The outcome of checking one summary.
 *
 * @param violations every problem found, in rule order; empty when the summary passes
 * @param split      the summary as the checker saw it (sentences and words)
 */
public record ValidationResult(List<Violation> violations, SplitText split) {

    public ValidationResult {
        violations = List.copyOf(violations);
    }

    public boolean ok() {
        return violations.isEmpty();
    }
}
