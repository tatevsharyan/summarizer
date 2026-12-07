package com.example.summarizer.loop;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.example.summarizer.config.SummarizerProperties;
import com.example.summarizer.extract.InputException;
import com.example.summarizer.llm.ChatTurn;
import com.example.summarizer.llm.ClaudeClient;
import com.example.summarizer.llm.ClaudeException;
import com.example.summarizer.llm.ClaudeReply;
import com.example.summarizer.llm.ClaudeRequest;
import com.example.summarizer.llm.PromptBuilder;
import com.example.summarizer.validate.ValidationResult;
import com.example.summarizer.validate.Validator;

/**
 * The attempt loop: ask Claude for a summary, check it, and on failure send the problems back
 * in the same conversation, until a summary passes or the attempts run out.
 */
@Service
public class SummarizationService {

    private static final Logger log = LoggerFactory.getLogger(SummarizationService.class);

    /** Stands in for an empty reply in the history; the API rejects empty assistant turns. */
    static final String EMPTY_REPLY_PLACEHOLDER = "(no summary)";

    private final ClaudeClient claude;
    private final PromptBuilder prompts;
    private final Validator validator;
    private final CostCalculator costs;
    private final SummarizerProperties properties;
    private final Clock clock;

    public SummarizationService(ClaudeClient claude, PromptBuilder prompts, Validator validator,
                                CostCalculator costs, SummarizerProperties properties, Clock clock) {
        this.claude = claude;
        this.prompts = prompts;
        this.validator = validator;
        this.costs = costs;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * If Claude fails after at least one attempt, the job stops and returns the best attempt
     * so far, with {@link SummaryResult#interruption()} saying what happened.
     *
     * @throws ClaudeException when Claude fails on the very first attempt
     * @throws InputException   when the request asks for more attempts than
     *                          {@code summarizer.max-attempts-limit} allows
     */
    public SummaryResult summarize(SummaryRequest request) {
        int maxAttempts = request.maxAttempts() != null ? request.maxAttempts() : properties.maxAttempts();
        if (maxAttempts > properties.maxAttemptsLimit()) {
            // Every attempt is a paid request, so a caller cannot ask for an unbounded number.
            throw new InputException(InputException.Kind.EMPTY, "At most " + properties.maxAttemptsLimit()
                    + " attempts are allowed (summarizer.max-attempts-limit); " + maxAttempts + " were asked for.");
        }
        String model = request.model() != null && !request.model().isBlank()
                ? request.model().strip()
                : properties.model();
        String system = prompts.systemPrompt(request.pattern());

        List<ChatTurn> conversation = new ArrayList<>();
        conversation.add(ChatTurn.user(prompts.firstMessage(request.text())));
        List<Attempt> attempts = new ArrayList<>();
        long jobStart = clock.millis();
        String interruption = null;

        for (int number = 1; number <= maxAttempts; number++) {
            long start = clock.millis();
            ClaudeReply reply;
            try {
                reply = claude.send(new ClaudeRequest(model, properties.effort(), system, conversation));
            } catch (ClaudeException e) {
                if (attempts.isEmpty()) {
                    throw e; // nothing to fall back on
                }
                interruption = "Claude stopped responding during attempt " + number + ": " + e.getMessage();
                log.warn("{}. Returning the best of {} earlier attempt(s).", interruption, attempts.size());
                break;
            }
            String summary = reply.text().strip();
            ValidationResult verdict = validator.validate(summary, request.pattern().rules());
            Attempt attempt = new Attempt(number, summary, verdict.violations(),
                    reply.inputTokens(), reply.outputTokens(),
                    costs.cost(reply.inputTokens(), reply.outputTokens()),
                    clock.millis() - start);
            attempts.add(attempt);
            log.info("Attempt {}/{}: {} ({} in / {} out tokens)", number, maxAttempts,
                    attempt.compliant() ? "accepted" : "rejected, " + attempt.violations().size() + " problem(s)",
                    attempt.inputTokens(), attempt.outputTokens());

            if (attempt.compliant()) {
                break;
            }
            if (number < maxAttempts) {
                conversation.add(ChatTurn.assistant(summary.isEmpty() ? EMPTY_REPLY_PLACEHOLDER : summary));
                conversation.add(ChatTurn.user(prompts.rejection(attempt.violations())));
            }
        }

        Attempt best = best(attempts);
        return new SummaryResult(best.summary(), best.compliant(), best.violations(), best.number(), model,
                attempts, totals(attempts, clock.millis() - jobStart), interruption);
    }

    /** The passing attempt if there is one, else the fewest problems; ties go to the later attempt. */
    static Attempt best(List<Attempt> attempts) {
        Attempt best = attempts.getFirst();
        for (Attempt attempt : attempts) {
            if (attempt.violations().size() <= best.violations().size()) {
                best = attempt;
            }
        }
        return best;
    }

    private static SummaryResult.Totals totals(List<Attempt> attempts, long durationMs) {
        return new SummaryResult.Totals(
                attempts.stream().mapToLong(Attempt::inputTokens).sum(),
                attempts.stream().mapToLong(Attempt::outputTokens).sum(),
                attempts.stream().map(Attempt::costUsd).reduce(BigDecimal.ZERO, BigDecimal::add),
                durationMs);
    }
}
