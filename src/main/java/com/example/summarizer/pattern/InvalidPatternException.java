package com.example.summarizer.pattern;

/** A pattern (preset or inline rules) that cannot be used. Maps to HTTP 400 / CLI exit 1. */
public class InvalidPatternException extends RuntimeException {

    public InvalidPatternException(String message) {
        super(message);
    }
}
