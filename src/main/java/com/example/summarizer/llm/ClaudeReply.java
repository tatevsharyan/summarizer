package com.example.summarizer.llm;

/**
 * Claude's answer to one request.
 *
 * @param text         the text of the reply (all text blocks joined); may be empty
 * @param inputTokens  input tokens billed for this request
 * @param outputTokens output tokens billed for this request, internal reasoning included
 */
public record ClaudeReply(String text, long inputTokens, long outputTokens) {

    public ClaudeReply {
        text = text == null ? "" : text;
    }
}
