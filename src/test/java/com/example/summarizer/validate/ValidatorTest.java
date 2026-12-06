package com.example.summarizer.validate;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.summarizer.rules.Bounds;
import com.example.summarizer.rules.Rule;
import com.example.summarizer.rules.SentenceCountRule;
import com.example.summarizer.rules.TotalCharsRule;
import com.example.summarizer.rules.Violation;
import com.example.summarizer.rules.WordsPerSentenceRule;
import com.example.summarizer.text.TextSplitter;

class ValidatorTest {

    private final Validator validator = new Validator(new TextSplitter());

    /** The example pattern from the brief: 5 sentences, no more than 10 words in each. */
    private final List<Rule> fiveShort = List.of(
            new SentenceCountRule(Bounds.exactly(5)),
            new WordsPerSentenceRule(Bounds.atMost(10)));

    @Test
    void acceptsASummaryThatFollowsEveryRule() {
        ValidationResult result = validator.validate("""
                Cats are small domesticated carnivorous mammals.
                They live alongside humans worldwide.
                People value them for companionship.
                Cats also hunt rodents and pests.
                Their behavior mixes independence with affection.
                """, fiveShort);

        assertThat(result.ok()).isTrue();
        assertThat(result.violations()).isEmpty();
        assertThat(result.split().sentenceCount()).isEqualTo(5);
    }

    @Test
    void collectsViolationsFromEveryRuleInRuleOrder() {
        ValidationResult result = validator.validate(
                "Short one. This sentence is definitely much longer than the ten word maximum allows.",
                fiveShort);

        assertThat(result.ok()).isFalse();
        assertThat(result.violations()).extracting(Violation::rule)
                .containsExactly("sentenceCount", "wordsPerSentence");
        assertThat(result.violations()).extracting(Violation::sentence)
                .containsExactly(null, 2);
    }

    @Test
    void emptySummaryAlwaysFailsEvenWithOnlyAMaximum() {
        ValidationResult result = validator.validate("   ", List.of(new TotalCharsRule(Bounds.atMost(280))));

        assertThat(result.ok()).isFalse();
        assertThat(result.violations()).singleElement().satisfies(v -> {
            assertThat(v.rule()).isEqualTo(Validator.NON_EMPTY);
            assertThat(v.message()).isEqualTo("The summary is empty.");
        });
    }

    @Test
    void noRulesMeansAnyNonEmptySummaryPasses() {
        assertThat(validator.validate("Anything at all.", List.of()).ok()).isTrue();
    }
}
