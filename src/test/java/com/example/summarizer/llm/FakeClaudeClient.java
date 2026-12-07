package com.example.summarizer.llm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import com.example.summarizer.MutableClock;

/**
 * A scripted Claude for tests: answers each request with the next scripted reply (or throws
 * the next scripted exception) and remembers every request it got.
 */
public class FakeClaudeClient implements ClaudeClient {

    private final Deque<Object> script = new ArrayDeque<>();
    private final List<ClaudeRequest> requests = new ArrayList<>();
    private MutableClock clock;
    private long millisPerCall;

    /** Each reply costs 1,000 input and 100 output tokens unless given otherwise. */
    public FakeClaudeClient reply(String... texts) {
        for (String text : texts) {
            script.add(new ClaudeReply(text, 1_000, 100));
        }
        return this;
    }

    public FakeClaudeClient reply(ClaudeReply reply) {
        script.add(reply);
        return this;
    }

    public FakeClaudeClient fail(RuntimeException exception) {
        script.add(exception);
        return this;
    }

    /** Every call moves {@code clock} forward by {@code millis}, as if Claude took that long. */
    public FakeClaudeClient taking(MutableClock clock, long millis) {
        this.clock = clock;
        this.millisPerCall = millis;
        return this;
    }

    /** Forgets the script and the requests, for a fake shared by several tests. */
    public FakeClaudeClient reset() {
        script.clear();
        requests.clear();
        return this;
    }

    @Override
    public ClaudeReply send(ClaudeRequest request) {
        requests.add(request);
        if (clock != null) {
            clock.advanceMillis(millisPerCall);
        }
        Object next = script.poll();
        if (next == null) {
            throw new AssertionError("FakeClaudeClient got more requests than scripted: " + requests.size());
        }
        if (next instanceof RuntimeException e) {
            throw e;
        }
        return (ClaudeReply) next;
    }

    public List<ClaudeRequest> requests() {
        return requests;
    }

    public ClaudeRequest lastRequest() {
        return requests.getLast();
    }
}
