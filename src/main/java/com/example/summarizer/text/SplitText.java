package com.example.summarizer.text;

import java.util.List;

/**
 * A summary split into sentences and words.
 *
 * @param normalized the summary trimmed, with every run of whitespace replaced by one space
 * @param sentences  the sentences in order; empty when the summary is blank
 */
public record SplitText(String normalized, List<Sentence> sentences) {

    public SplitText {
        sentences = List.copyOf(sentences);
    }

    public int sentenceCount() {
        return sentences.size();
    }

    public int totalWords() {
        return sentences.stream().mapToInt(Sentence::wordCount).sum();
    }

    /** Characters of the normalized summary, spaces included, counted as Unicode code points. */
    public int totalChars() {
        return normalized.codePointCount(0, normalized.length());
    }

    public boolean isEmpty() {
        return sentences.isEmpty();
    }
}
