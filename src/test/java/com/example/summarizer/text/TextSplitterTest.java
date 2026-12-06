package com.example.summarizer.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class TextSplitterTest {

    private final TextSplitter splitter = new TextSplitter();

    private List<String> sentences(String text) {
        return splitter.split(text).sentences().stream().map(Sentence::text).toList();
    }

    @Test
    void splitsOnPeriodExclamationAndQuestionMark() {
        assertThat(sentences("One two. Three four! Five six? Seven."))
                .containsExactly("One two.", "Three four!", "Five six?", "Seven.");
    }

    @Test
    void numbersSentencesFromOne() {
        assertThat(splitter.split("A b. C d.").sentences())
                .extracting(Sentence::number)
                .containsExactly(1, 2);
    }

    @Test
    void aRunOfEndingMarksCountsOnce() {
        assertThat(sentences("Really?! Yes... Done!!!"))
                .containsExactly("Really?!", "Yes...", "Done!!!");
    }

    @Test
    void textWithoutFinalMarkIsTheLastSentence() {
        assertThat(sentences("First one. Then no ending"))
                .containsExactly("First one.", "Then no ending");
    }

    @Test
    void singleSentenceWithoutAnyMark() {
        assertThat(sentences("just some words")).containsExactly("just some words");
    }

    @Test
    void markInsideATokenDoesNotSplit() {
        assertThat(sentences("Version 2.5 shipped. Visit example.com today."))
                .containsExactly("Version 2.5 shipped.", "Visit example.com today.");
    }

    @Test
    void closingQuoteOrBracketAfterTheMarkStillEndsTheSentence() {
        assertThat(sentences("He said \"stop.\" Then left. (It rained.) End."))
                .containsExactly("He said \"stop.\"", "Then left.", "(It rained.)", "End.");
    }

    @Test
    void abbreviationsEndASentenceUnderTheSimpleRules() {
        assertThat(sentences("Dr. Smith arrived.")).containsExactly("Dr.", "Smith arrived.");
    }

    @Test
    void collapsesWhitespaceIncludingNewlinesAndTabs() {
        SplitText split = splitter.split("  One   two.\n\nThree\tfour.  ");
        assertThat(split.normalized()).isEqualTo("One two. Three four.");
        assertThat(split.sentences()).extracting(Sentence::text)
                .containsExactly("One two.", "Three four.");
    }

    @Test
    void punctuationOnlyPiecesAreNotSentences() {
        assertThat(sentences("First. ... Second. — !")).containsExactly("First.", "Second.");
    }

    @Test
    void wordsNeedALetterOrDigit() {
        Sentence sentence = splitter.split("Costs rose 12% — again, in 2024 (sadly) !").sentences().get(0);
        assertThat(sentence.words())
                .containsExactly("Costs", "rose", "12%", "again,", "in", "2024", "(sadly)");
    }

    @Test
    void countsNonLatinWords() {
        SplitText split = splitter.split("Բարև աշխարհ. Привет мир!");
        assertThat(split.sentenceCount()).isEqualTo(2);
        assertThat(split.totalWords()).isEqualTo(4);
    }

    @Test
    void totalsAreComputedOnTheNormalizedText() {
        SplitText split = splitter.split("One two.   Three!");
        assertThat(split.totalWords()).isEqualTo(3);
        assertThat(split.totalChars()).isEqualTo("One two. Three!".length());
    }

    @Test
    void charactersAreCodePointsSoEmojiCountOnce() {
        assertThat(splitter.split("Hi 👋.").totalChars()).isEqualTo(5);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\n\t", "...", "—"})
    void blankOrPunctuationOnlyTextHasNoSentences(String text) {
        SplitText split = splitter.split(text);
        assertThat(split.isEmpty()).isTrue();
        assertThat(split.totalWords()).isZero();
    }
}
