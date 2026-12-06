package com.example.summarizer.rules;

import java.util.List;

import com.example.summarizer.text.SplitText;

/** A check on the form of a summary. */
public interface Rule {

    /** The rule type, as used in config and requests, e.g. {@code sentenceCount}. */
    String type();

    /** The rule as one instruction for Claude, e.g. "The summary has exactly 5 sentences." */
    String describe();

    /** Every way the summary breaks this rule; empty when it follows it. */
    List<Violation> check(SplitText summary);
}
