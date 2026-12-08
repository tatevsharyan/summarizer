package com.example.summarizer.llm;

import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.BadRequestException;
import com.anthropic.errors.InternalServerException;
import com.anthropic.errors.NotFoundException;
import com.anthropic.errors.OverloadedException;
import com.anthropic.errors.PermissionDeniedException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.example.summarizer.config.Effort;

/**
 * The real {@link ClaudeClient}, using the official Anthropic Java SDK.
 *
 * <p>The SDK client is created on first use, so the application starts without credentials;
 * a missing key shows up as a clear error on the first request. The SDK retries network
 * errors, rate limits and overloads by itself before an error reaches this class.
 */
@Component
public class AnthropicClaudeClient implements ClaudeClient {

    private static final Logger log = LoggerFactory.getLogger(AnthropicClaudeClient.class);

    /** Room for Claude's internal reasoning plus a short summary. */
    static final long MAX_TOKENS = 16_000L;

    static final String NO_CREDENTIALS =
            "No Anthropic credentials found. Run `ant auth login`, or set ANTHROPIC_API_KEY"
                    + " (or ANTHROPIC_AUTH_TOKEN for a token sent as \"Authorization: Bearer\").";

    /** The environment variables the SDK reads credentials from, as {@code x-api-key} and as a bearer token. */
    static final String API_KEY_VARIABLE = "ANTHROPIC_API_KEY";
    static final String AUTH_TOKEN_VARIABLE = "ANTHROPIC_AUTH_TOKEN";

    private final Supplier<AnthropicClient> clientFactory;
    private final Function<String, String> environment;
    private volatile AnthropicClient client;

    /**
     * Production: credentials from {@code ant auth login}, {@code ANTHROPIC_API_KEY} or
     * {@code ANTHROPIC_AUTH_TOKEN}.
     */
    @Autowired
    public AnthropicClaudeClient() {
        this(AnthropicOkHttpClient::fromEnv, System::getenv);
    }

    /** Tests: a client pointed at a local server, and the environment to explain a 401 with. */
    AnthropicClaudeClient(Supplier<AnthropicClient> clientFactory, Function<String, String> environment) {
        this.clientFactory = clientFactory;
        this.environment = environment;
    }

    @Override
    public ClaudeReply send(ClaudeRequest request) {
        Message message;
        try {
            message = client().messages().create(toParams(request));
        } catch (UnauthorizedException e) {
            throw new ClaudeException(unauthorizedMessage(), e);
        } catch (PermissionDeniedException e) {
            throw new ClaudeException("These credentials may not use " + request.model() + " (403).", e);
        } catch (NotFoundException e) {
            throw new ClaudeException("Unknown model \"" + request.model() + "\" (404).", e);
        } catch (BadRequestException e) {
            throw new ClaudeException("Claude rejected the request (400): " + e.getMessage(), e);
        } catch (RateLimitException e) {
            throw new ClaudeException("Rate limited by the Anthropic API (429), even after retries.", e);
        } catch (OverloadedException e) {
            throw new ClaudeException("The Anthropic API is overloaded (529), even after retries.", e);
        } catch (InternalServerException e) {
            throw new ClaudeException("The Anthropic API had a server error (" + e.statusCode() + ").", e);
        } catch (AnthropicServiceException e) {
            throw new ClaudeException("The Anthropic API returned an error (" + e.statusCode() + "): "
                    + e.getMessage(), e);
        } catch (AnthropicIoException e) {
            throw new ClaudeException("Could not reach the Anthropic API: " + e.getMessage(), e);
        }
        return toReply(message);
    }

    /**
     * A 401 means different things depending on where the credentials came from: a key that is
     * set but wrong (or in the wrong variable), or no key at all and no valid sign-in.
     */
    String unauthorizedMessage() {
        boolean apiKey = isSet(API_KEY_VARIABLE);
        boolean authToken = isSet(AUTH_TOKEN_VARIABLE);
        if (apiKey && !authToken) {
            return "Anthropic rejected the key in " + API_KEY_VARIABLE + " (401). It may be mistyped or revoked."
                    + " A token meant for the \"Authorization: Bearer\" header belongs in "
                    + AUTH_TOKEN_VARIABLE + " instead.";
        }
        if (authToken && !apiKey) {
            return "Anthropic rejected the token in " + AUTH_TOKEN_VARIABLE + " (401). It may be mistyped,"
                    + " expired or revoked. A key meant for the \"x-api-key\" header belongs in "
                    + API_KEY_VARIABLE + " instead.";
        }
        if (apiKey) {
            return "Anthropic rejected the credentials in " + API_KEY_VARIABLE + " and " + AUTH_TOKEN_VARIABLE
                    + " (401). Keep only the valid one, and check that it is not revoked.";
        }
        return "Anthropic rejected the request as unauthenticated (401): neither " + API_KEY_VARIABLE + " nor "
                + AUTH_TOKEN_VARIABLE + " is set, and there is no valid `ant auth login` sign-in."
                + " Run `ant auth login` (again, if it expired), or set " + API_KEY_VARIABLE + ".";
    }

    private boolean isSet(String variable) {
        String value = environment.apply(variable);
        return value != null && !value.isBlank();
    }

    private AnthropicClient client() {
        AnthropicClient current = client;
        if (current == null) {
            synchronized (this) {
                if (client == null) {
                    try {
                        client = clientFactory.get();
                    } catch (RuntimeException e) {
                        throw new ClaudeException(NO_CREDENTIALS + " (" + e.getMessage() + ")", e);
                    }
                }
                current = client;
            }
        }
        return current;
    }

    static MessageCreateParams toParams(ClaudeRequest request) {
        MessageCreateParams.Builder params = MessageCreateParams.builder()
                .model(request.model())
                .maxTokens(MAX_TOKENS)
                .system(request.system())
                .outputConfig(OutputConfig.builder().effort(toSdk(request.effort())).build());
        for (ChatTurn turn : request.messages()) {
            switch (turn.role()) {
                case USER -> params.addUserMessage(turn.text());
                case ASSISTANT -> params.addAssistantMessage(turn.text());
            }
        }
        return params.build();
    }

    static ClaudeReply toReply(Message message) {
        StopReason stop = message.stopReason().orElse(null);
        if (StopReason.REFUSAL.equals(stop)) {
            String reason = message.stopDetails()
                    .map(details -> " (" + details.category() + ")")
                    .orElse("");
            throw new ClaudeException("Claude declined to summarize this text" + reason + ".");
        }
        if (StopReason.MAX_TOKENS.equals(stop)) {
            log.warn("Claude's reply was cut off at {} tokens; the checker will see a partial summary.", MAX_TOKENS);
        }
        String text = message.content().stream()
                .flatMap(block -> block.text().stream())
                .map(textBlock -> textBlock.text())
                .collect(Collectors.joining());
        return new ClaudeReply(text, message.usage().inputTokens(), message.usage().outputTokens());
    }

    private static OutputConfig.Effort toSdk(Effort effort) {
        return switch (effort) {
            case LOW -> OutputConfig.Effort.LOW;
            case MEDIUM -> OutputConfig.Effort.MEDIUM;
            case HIGH -> OutputConfig.Effort.HIGH;
            case XHIGH -> OutputConfig.Effort.XHIGH;
            case MAX -> OutputConfig.Effort.MAX;
        };
    }
}
