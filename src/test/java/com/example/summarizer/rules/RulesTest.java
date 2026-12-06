package com.example.summarizer.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.example.summarizer.text.SplitText;
import com.example.summarizer.text.TextSplitter;

class RulesTest {

    private final TextSplitter splitter = new TextSplitter();

    private List<Violation> check(Rule rule, String summary) {
        SplitText split = splitter.split(summary);
        return rule.check(split);
    }

    @Nested
    class SentenceCount {

        private final Rule exactlyFive = new SentenceCountRule(Bounds.exactly(5));

        @Test
        void passesWithTheExactCount() {
            assertThat(check(exactlyFive, "A a. B b. C c. D d. E e.")).isEmpty();
        }

        @Test
        void failsWithTooMany() {
            List<Violation> violations = check(exactlyFive, "A. B. C. D. E. F.");
            assertThat(violations).singleElement().satisfies(v -> {
                assertThat(v.rule()).isEqualTo("sentenceCount");
                assertThat(v.sentence()).isNull();
                assertThat(v.actual()).isEqualTo(6);
                assertThat(v.message()).isEqualTo("The summary has 6 sentences; expected exactly 5.");
            });
        }

        @Test
        void failsWithTooFewUsingSingular() {
            assertThat(check(exactlyFive, "Only one.")).singleElement()
                    .extracting(Violation::message)
                    .isEqualTo("The summary has 1 sentence; expected exactly 5.");
        }

        @Test
        void rangeAndDescription() {
            Rule rule = new SentenceCountRule(Bounds.between(2, 3));
            assertThat(check(rule, "A. B.")).isEmpty();
            assertThat(check(rule, "A. B. C. D.")).hasSize(1);
            assertThat(rule.describe()).isEqualTo("The summary has between 2 and 3 sentences.");
        }
    }

    @Nested
    class WordsPerSentence {

        private final Rule maxTen = new WordsPerSentenceRule(Bounds.atMost(10));

        @Test
        void passesWhenEverySentenceFits() {
            assertThat(check(maxTen, "One two three four five six seven eight nine ten. Short one."))
                    .isEmpty();
        }

        @Test
        void reportsEachLongSentenceWithItsNumberAndText() {
            String summary = "Fine here. "
                    + "This second sentence has far too many words in it for the rule. "
                    + "Fine again. "
                    + "And this fourth one is also way too long for the ten word limit.";
            List<Violation> violations = check(maxTen, summary);

            assertThat(violations).extracting(Violation::sentence).containsExactly(2, 4);
            assertThat(violations).extracting(Violation::actual).containsExactly(13, 14);
            assertThat(violations.get(0).message()).isEqualTo(
                    "Sentence 2 has 13 words; max is 10: "
                            + "\"This second sentence has far too many words in it for the rule.\"");
        }

        @Test
        void minimumWords() {
            Rule rule = new WordsPerSentenceRule(Bounds.atLeast(3));
            assertThat(check(rule, "Too short. This one is fine."))
                    .singleElement()
                    .satisfies(v -> {
                        assertThat(v.sentence()).isEqualTo(1);
                        assertThat(v.message()).startsWith("Sentence 1 has 2 words; min is 3");
                    });
        }

        @Test
        void punctuationTokensAreNotCounted() {
            assertThat(check(new WordsPerSentenceRule(Bounds.atMost(3)), "One — two — three!"))
                    .isEmpty();
        }

        @Test
        void description() {
            assertThat(maxTen.describe()).isEqualTo("Each sentence has at most 10 words.");
        }
    }

    @Nested
    class TotalWords {

        private final Rule maxFive = new TotalWordsRule(Bounds.atMost(5));

        @Test
        void countsAcrossSentences() {
            assertThat(check(maxFive, "One two. Three four five.")).isEmpty();
            assertThat(check(maxFive, "One two three. Four five six.")).singleElement()
                    .extracting(Violation::message)
                    .isEqualTo("The summary has 6 words in total; max is 5.");
        }

        @Test
        void description() {
            assertThat(maxFive.describe()).isEqualTo("The whole summary has at most 5 words in total.");
        }
    }

    @Nested
    class TotalChars {

        private final Rule maxTwenty = new TotalCharsRule(Bounds.atMost(20));

        @Test
        void countsSpacesAndPunctuationOfTheNormalizedText() {
            assertThat(check(maxTwenty, "Exactly twenty chars")).isEmpty(); // 20 characters
            assertThat(check(maxTwenty, "Exactly   twenty   chars")).isEmpty(); // collapsed to 20
            assertThat(check(maxTwenty, "Exactly twenty chars!")).singleElement()
                    .extracting(Violation::message)
                    .isEqualTo("The summary has 21 characters in total; max is 20.");
        }

        @Test
        void description() {
            assertThat(maxTwenty.describe()).isEqualTo(
                    "The whole summary has at most 20 characters in total, counting spaces and punctuation.");
        }
    }
}
