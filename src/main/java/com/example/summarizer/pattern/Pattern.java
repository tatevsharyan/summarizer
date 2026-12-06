package com.example.summarizer.pattern;

import java.util.List;

import com.example.summarizer.rules.Rule;

/** The rules a summary must follow, in a fixed order. */
public record Pattern(List<Rule> rules) {

    public Pattern {
        rules = List.copyOf(rules);
    }

    /** One instruction per rule, for the prompt to Claude. */
    public List<String> describe() {
        return rules.stream().map(Rule::describe).toList();
    }
}
