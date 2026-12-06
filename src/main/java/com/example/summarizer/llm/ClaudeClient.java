package com.example.summarizer.llm;

/** Sends a conversation to Claude. The real one uses the Anthropic SDK; tests use a fake. */
public interface ClaudeClient {

    /**
     * @throws ClaudeException when the API call fails after the SDK's own retries, or Claude
     *                         declines to answer
     */
    ClaudeReply send(ClaudeRequest request);
}
