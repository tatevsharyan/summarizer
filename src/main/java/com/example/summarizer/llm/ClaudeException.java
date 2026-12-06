package com.example.summarizer.llm;

/** Claude could not be reached or did not answer. Maps to HTTP 502 / CLI exit 3. */
public class ClaudeException extends RuntimeException {

    public ClaudeException(String message) {
        super(message);
    }

    public ClaudeException(String message, Throwable cause) {
        super(message, cause);
    }
}
