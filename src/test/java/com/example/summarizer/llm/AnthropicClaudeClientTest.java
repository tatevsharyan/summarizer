package com.example.summarizer.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.example.summarizer.config.Effort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

/**
 * Runs the real SDK against a local server that imitates {@code POST /v1/messages}, so the
 * JSON we send and the JSON we parse are both checked without network access.
 */
class AnthropicClaudeClientTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private HttpServer server;
    private final List<JsonNode> received = new CopyOnWriteArrayList<>();
    private volatile int status = 200;
    private volatile String body = "";

    private AnthropicClaudeClient client;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            received.add(JSON.readTree(exchange.getRequestBody()));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        client = new AnthropicClaudeClient(() -> AnthropicOkHttpClient.builder()
                .baseUrl(baseUrl)
                .apiKey("test-key")
                .maxRetries(0)
                .build(), NO_VARIABLES);
    }

    private static final Function<String, String> NO_VARIABLES = name -> null;

    /** The same local server, with these environment variables set. */
    private AnthropicClaudeClient clientWith(Map<String, String> environment) {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        return new AnthropicClaudeClient(() -> AnthropicOkHttpClient.builder()
                .baseUrl(baseUrl)
                .apiKey("test-key")
                .maxRetries(0)
                .build(), environment::get);
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private void respond(int status, String body) {
        this.status = status;
        this.body = body;
    }

    private static String message(String stopReason, String... texts) {
        StringBuilder content = new StringBuilder();
        for (String text : texts) {
            if (!content.isEmpty()) {
                content.append(',');
            }
            content.append("{\"type\":\"text\",\"text\":\"").append(text).append("\"}");
        }
        return """
                {"id":"msg_test","type":"message","role":"assistant","model":"claude-haiku-5-5",
                 "content":[%s],"stop_reason":"%s","stop_sequence":null,
                 "usage":{"input_tokens":1234,"output_tokens":56}}
                """.formatted(content, stopReason);
    }

    private static ClaudeRequest request() {
        return new ClaudeRequest("claude-haiku-5-5", Effort.MEDIUM, "SYSTEM PROMPT", List.of(
                ChatTurn.user("Summarize this."),
                ChatTurn.assistant("First try."),
                ChatTurn.user("REJECTED. Problems: ...")));
    }

    private static String errorBody(String type, String message) {
        return "{\"type\":\"error\",\"error\":{\"type\":\"" + type + "\",\"message\":\"" + message + "\"}}";
    }

    @Test
    void sendsModelSystemEffortAndTheWholeConversation() {
        respond(200, message("end_turn", "A summary."));

        client.send(request());

        JsonNode sent = received.getFirst();
        assertThat(sent.path("model").asText()).isEqualTo("claude-haiku-5-5");
        assertThat(sent.path("max_tokens").asLong()).isEqualTo(AnthropicClaudeClient.MAX_TOKENS);
        assertThat(sent.path("system").asText()).isEqualTo("SYSTEM PROMPT");
        assertThat(sent.path("output_config").path("effort").asText()).isEqualTo("medium");
        assertThat(sent.has("thinking")).as("thinking is left at the model default").isFalse();

        JsonNode messages = sent.path("messages");
        assertThat(messages).hasSize(3);
        assertThat(messages.get(0).path("role").asText()).isEqualTo("user");
        assertThat(messages.get(1).path("role").asText()).isEqualTo("assistant");
        assertThat(messages.get(2).path("role").asText()).isEqualTo("user");
        assertThat(messages.get(1).toString()).contains("First try.");
    }

    @Test
    void readsTextAndTokenCounts() {
        respond(200, message("end_turn", "Part one. ", "Part two."));

        ClaudeReply reply = client.send(request());

        assertThat(reply.text()).isEqualTo("Part one. Part two.");
        assertThat(reply.inputTokens()).isEqualTo(1234);
        assertThat(reply.outputTokens()).isEqualTo(56);
    }

    @Test
    void aCutOffReplyIsStillReturnedForTheCheckerToJudge() {
        respond(200, message("max_tokens", "Half a summ"));

        assertThat(client.send(request()).text()).isEqualTo("Half a summ");
    }

    @Test
    void aRefusalBecomesAClaudeException() {
        respond(200, message("refusal"));

        assertThatThrownBy(() -> client.send(request()))
                .isInstanceOf(ClaudeException.class)
                .hasMessageStartingWith("Claude declined to summarize this text");
    }

    @Test
    void unauthorizedWithNoVariableSetPointsAtSigningIn() {
        respond(401, errorBody("authentication_error", "invalid x-api-key"));

        assertThatThrownBy(() -> client.send(request()))
                .isInstanceOf(ClaudeException.class)
                .hasMessage("Anthropic rejected the request as unauthenticated (401): neither ANTHROPIC_API_KEY"
                        + " nor ANTHROPIC_AUTH_TOKEN is set, and there is no valid `ant auth login` sign-in."
                        + " Run `ant auth login` (again, if it expired), or set ANTHROPIC_API_KEY.");
    }

    @Test
    void unauthorizedWithAnApiKeySetBlamesThatKey() {
        respond(401, errorBody("authentication_error", "invalid x-api-key"));

        assertThatThrownBy(() -> clientWith(Map.of("ANTHROPIC_API_KEY", "sk-ant-wrong")).send(request()))
                .isInstanceOf(ClaudeException.class)
                .hasMessageStartingWith("Anthropic rejected the key in ANTHROPIC_API_KEY (401).")
                .hasMessageContaining("belongs in ANTHROPIC_AUTH_TOKEN instead")
                .hasMessageNotContaining("sk-ant-wrong");
    }

    @Test
    void unauthorizedWithATokenSetBlamesThatToken() {
        respond(401, errorBody("authentication_error", "invalid bearer token"));

        assertThatThrownBy(() -> clientWith(Map.of("ANTHROPIC_AUTH_TOKEN", "t")).send(request()))
                .isInstanceOf(ClaudeException.class)
                .hasMessageStartingWith("Anthropic rejected the token in ANTHROPIC_AUTH_TOKEN (401).")
                .hasMessageContaining("belongs in ANTHROPIC_API_KEY instead");
    }

    @Test
    void unauthorizedWithBothSetNamesBoth() {
        respond(401, errorBody("authentication_error", "invalid"));

        assertThatThrownBy(() -> clientWith(Map.of("ANTHROPIC_API_KEY", "k", "ANTHROPIC_AUTH_TOKEN", "t"))
                .send(request()))
                .isInstanceOf(ClaudeException.class)
                .hasMessageStartingWith("Anthropic rejected the credentials in ANTHROPIC_API_KEY and"
                        + " ANTHROPIC_AUTH_TOKEN (401).");
    }

    @Test
    void aBlankVariableCountsAsNotSet() {
        respond(401, errorBody("authentication_error", "invalid"));

        assertThatThrownBy(() -> clientWith(Map.of("ANTHROPIC_API_KEY", " ")).send(request()))
                .hasMessageStartingWith("Anthropic rejected the request as unauthenticated (401)");
    }

    @Test
    void unknownModel() {
        respond(404, errorBody("not_found_error", "model: claude-nope"));

        assertThatThrownBy(() -> client.send(new ClaudeRequest("claude-nope", Effort.LOW, "s",
                List.of(ChatTurn.user("x")))))
                .isInstanceOf(ClaudeException.class)
                .hasMessage("Unknown model \"claude-nope\" (404).");
    }

    @Test
    void rateLimit() {
        respond(429, errorBody("rate_limit_error", "slow down"));

        assertThatThrownBy(() -> client.send(request()))
                .isInstanceOf(ClaudeException.class)
                .hasMessageContaining("Rate limited");
    }

    @Test
    void serverError() {
        respond(500, errorBody("api_error", "boom"));

        assertThatThrownBy(() -> client.send(request()))
                .isInstanceOf(ClaudeException.class)
                .hasMessage("The Anthropic API had a server error (500).");
    }

    @Test
    void unreachableApi() {
        server.stop(0);

        assertThatThrownBy(() -> client.send(request()))
                .isInstanceOf(ClaudeException.class)
                .hasMessageStartingWith("Could not reach the Anthropic API");
    }

    @Test
    void missingCredentialsAreReportedOnFirstUseNotAtStartup() {
        AnthropicClaudeClient noCredentials = new AnthropicClaudeClient(() -> {
            throw new IllegalStateException("apiKey or authToken required");
        }, NO_VARIABLES);

        assertThatThrownBy(() -> noCredentials.send(request()))
                .isInstanceOf(ClaudeException.class)
                .hasMessageStartingWith(AnthropicClaudeClient.NO_CREDENTIALS);
    }
}
