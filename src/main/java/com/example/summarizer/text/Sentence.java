package com.example.summarizer.text;

import java.util.List;

/**
 * One sentence of a summary.
 *
 * @param number 1-based position in the summary, as shown to the user and to Claude
 * @param text   the sentence, with whitespace already collapsed
 * @param words  the tokens that count as words (see {@link TextSplitter})
 */
public record Sentence(int number, String text, List<String> words) {

    public Sentence {
        words = List.copyOf(words);
    }

    public int wordCount() {
        return words.size();
    }
}
