package com.example.summarizer.text;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * Splits a summary into sentences and words using deliberately simple rules, so that the
 * same rules can be explained to Claude in one line of the prompt:
 *
 * <ul>
 *   <li>The text is trimmed and every run of whitespace becomes one space.</li>
 *   <li>A sentence ends with {@code .}, {@code !} or {@code ?} (a run such as {@code ?!}
 *       counts once), optionally followed by closing quotes or brackets, and then whitespace
 *       or the end of the text. Leftover text without an ending mark is the last sentence.</li>
 *   <li>A word is a space-separated token that contains at least one letter or digit, so
 *       a lone dash or emoji is not a word.</li>
 *   <li>A piece with no words (for example a stray "...") is not counted as a sentence.</li>
 * </ul>
 *
 * Abbreviations such as "Dr." end a sentence under these rules; that is intentional.
 */
@Component
public class TextSplitter {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    /** Whitespace that comes right after a sentence ending (terminators plus closing marks). */
    private static final Pattern SENTENCE_BREAK =
            Pattern.compile("(?<=[.!?][\"'”’»)\\]]{0,3})\\s+");

    private static final Pattern HAS_LETTER_OR_DIGIT = Pattern.compile("[\\p{L}\\p{N}]");

    public SplitText split(String text) {
        String normalized = normalize(text);
        if (normalized.isEmpty()) {
            return new SplitText("", List.of());
        }

        List<Sentence> sentences = new ArrayList<>();
        for (String part : SENTENCE_BREAK.split(normalized)) {
            List<String> words = words(part);
            // A stray "..." or "—." between sentences is punctuation, not a sentence.
            if (!words.isEmpty()) {
                sentences.add(new Sentence(sentences.size() + 1, part, words));
            }
        }
        return new SplitText(normalized, sentences);
    }

    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return WHITESPACE.matcher(text.strip()).replaceAll(" ");
    }

    static List<String> words(String sentence) {
        return Arrays.stream(sentence.split(" "))
                .filter(token -> HAS_LETTER_OR_DIGIT.matcher(token).find())
                .toList();
    }
}
