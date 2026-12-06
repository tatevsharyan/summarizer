package com.example.summarizer.llm;

import java.util.List;

import com.example.summarizer.config.Effort;

/**
 * One call to Claude: the whole conversation so far (the API is stateless).
 *
 * @param messages alternating user/assistant turns, starting and ending with a user turn
 */
public record ClaudeRequest(String model, Effort effort, String system, List<ChatTurn> messages) {

    public ClaudeRequest {
        messages = List.copyOf(messages);
    }
}
