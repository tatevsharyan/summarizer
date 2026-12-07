package com.example.summarizer.loop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import com.example.summarizer.MutableClock;
import com.example.summarizer.config.Effort;
import com.example.summarizer.config.SummarizerProperties;
import com.example.summarizer.config.SummarizerProperties.Pricing;
import com.example.summarizer.config.SummarizerProperties.Rate;
import com.example.summarizer.extract.InputException;
import com.example.summarizer.llm.ChatTurn;
import com.example.summarizer.llm.ClaudeException;
import com.example.summarizer.llm.ClaudeReply;
import com.example.summarizer.llm.ClaudeRequest;
import com.example.summarizer.llm.FakeClaudeClient;
import com.example.summarizer.llm.PromptBuilder;
import com.example.summarizer.pattern.BoundsSpec;
import com.example.summarizer.pattern.Pattern;
import com.example.summarizer.pattern.PatternSpec;
import com.example.summarizer.rules.Violation;
import com.example.summarizer.text.TextSplitter;
import com.example.summarizer.validate.Validator;

class SummarizationServiceTest {

    private static final String TEXT = "A long article about cats and their habits.";

    /** 5 sentences, at most 10 words each. */
    private static final Pattern FIVE_SHORT =
            new PatternSpec(BoundsSpec.exactly(5), BoundsSpec.atMost(10), null, null).toPattern();

    private static final String GOOD = "Cats are pets. They hunt mice. They sleep a lot. They purr. People love cats.";
    /** One problem: only 4 sentences. */
    private static final String ONE_PROBLEM = "Cats are pets. They hunt mice. They sleep a lot. They purr.";
    private static final String ONE_PROBLEM_TOO = "Cats are small. Cats hunt. Cats nap. Cats purr.";
    /** Two problems: 4 sentences, and the first has 12 words. */
    private static final String TWO_PROBLEMS =
            "Cats are small furry pets that many people keep in their homes. They hunt. They sleep. They purr.";

    private final SummarizerProperties properties = new SummarizerProperties(
            "claude-haiku-5-5", Effort.MEDIUM, 5, 10, 400_000, DataSize.ofMegabytes(20),
            new Pricing(100_000,
                    new Rate(new BigDecimal("0.10"), new BigDecimal("0.50")),
                    new Rate(new BigDecimal("0.50"), new BigDecimal("2.50"))),
            Map.of());

    private final MutableClock clock = new MutableClock();
    private final FakeClaudeClient claude = new FakeClaudeClient();
    private final PromptBuilder prompts = new PromptBuilder();
    private final SummarizationService service = new SummarizationService(
            claude, prompts, new Validator(new TextSplitter()), new CostCalculator(properties), properties, clock);

    @Test
    void acceptsAPassingFirstAttempt() {
        claude.reply(GOOD);

        SummaryResult result = service.summarize(SummaryRequest.of(TEXT, FIVE_SHORT));

        assertThat(result.compliant()).isTrue();
        assertThat(result.summary()).isEqualTo(GOOD);
        assertThat(result.violations()).isEmpty();
        assertThat(result.bestAttempt()).isEqualTo(1);
        assertThat(result.attempts()).hasSize(1);

        ClaudeRequest request = claude.lastRequest();
        assertThat(request.model()).isEqualTo("claude-haiku-5-5");
        assertThat(request.effort()).isEqualTo(Effort.MEDIUM);
        assertThat(request.system()).isEqualTo(prompts.systemPrompt(FIVE_SHORT));
        assertThat(request.messages()).containsExactly(ChatTurn.user(prompts.firstMessage(TEXT)));
    }

    @Test
    void sendsTheProblemsBackInTheSameConversationAndRetries() {
        claude.reply(ONE_PROBLEM, GOOD);

        SummaryResult result = service.summarize(SummaryRequest.of(TEXT, FIVE_SHORT));

        assertThat(result.compliant()).isTrue();
        assertThat(result.bestAttempt()).isEqualTo(2);
        assertThat(result.attempts()).extracting(Attempt::compliant).containsExactly(false, true);

        List<Violation> firstProblems = result.attempts().getFirst().violations();
        assertThat(firstProblems).extracting(Violation::message)
                .containsExactly("The summary has 4 sentences; expected exactly 5.");
        assertThat(claude.requests().get(1).messages()).containsExactly(
                ChatTurn.user(prompts.firstMessage(TEXT)),
                ChatTurn.assistant(ONE_PROBLEM),
                ChatTurn.user(prompts.rejection(firstProblems)));
    }

    @Test
    void afterTheLastAttemptReturnsTheOneWithFewestProblems() {
        claude.reply(TWO_PROBLEMS, ONE_PROBLEM, TWO_PROBLEMS, TWO_PROBLEMS, TWO_PROBLEMS);

        SummaryResult result = service.summarize(SummaryRequest.of(TEXT, FIVE_SHORT));

        assertThat(result.compliant()).isFalse();
        assertThat(result.bestAttempt()).isEqualTo(2);
        assertThat(result.summary()).isEqualTo(ONE_PROBLEM);
        assertThat(result.violations()).hasSize(1);
        assertThat(result.attempts()).extracting(a -> a.violations().size()).containsExactly(2, 1, 2, 2, 2);
        // 5 requests; the last carries 4 rejected summaries and 4 rejections after the text.
        assertThat(claude.requests()).hasSize(5);
        assertThat(claude.lastRequest().messages()).hasSize(9);
    }

    @Test
    void aTieGoesToTheLaterAttempt() {
        claude.reply(ONE_PROBLEM, TWO_PROBLEMS, ONE_PROBLEM_TOO);

        SummaryResult result = service.summarize(new SummaryRequest(TEXT, FIVE_SHORT, 3, null));

        assertThat(result.bestAttempt()).isEqualTo(3);
        assertThat(result.summary()).isEqualTo(ONE_PROBLEM_TOO);
    }

    @Test
    void requestCanOverrideMaxAttemptsAndModel() {
        claude.reply(ONE_PROBLEM, ONE_PROBLEM);

        SummaryResult result = service.summarize(new SummaryRequest(TEXT, FIVE_SHORT, 2, " claude-sonnet-5-5 "));

        assertThat(result.attempts()).hasSize(2);
        assertThat(result.model()).isEqualTo("claude-sonnet-5-5");
        assertThat(claude.requests()).extracting(ClaudeRequest::model)
                .containsOnly("claude-sonnet-5-5");
    }

    @Test
    void summaryIsTrimmedBeforeItIsCheckedAndReturned() {
        claude.reply("\n  " + GOOD + "  \n");

        assertThat(service.summarize(SummaryRequest.of(TEXT, FIVE_SHORT)).summary()).isEqualTo(GOOD);
    }

    @Test
    void anEmptyReplyIsRejectedAndKeptInTheHistoryAsAPlaceholder() {
        claude.reply("   ", GOOD);

        SummaryResult result = service.summarize(SummaryRequest.of(TEXT, FIVE_SHORT));

        assertThat(result.attempts().getFirst().violations()).extracting(Violation::rule)
                .contains("nonEmpty");
        assertThat(claude.lastRequest().messages().get(1))
                .isEqualTo(ChatTurn.assistant(SummarizationService.EMPTY_REPLY_PLACEHOLDER));
    }

    @Test
    void pricesEachAttemptAtTheRateForItsOwnInputSizeAndTimesIt() {
        claude.taking(clock, 1_500)
                .reply(new ClaudeReply(ONE_PROBLEM, 1_000, 100))      // standard rate
                .reply(new ClaudeReply(GOOD, 200_000, 100));          // over 100K: long-prompt rate

        SummaryResult result = service.summarize(SummaryRequest.of(TEXT, FIVE_SHORT));

        // (1,000 × 0.10 + 100 × 0.50) / 1M = 0.000150
        assertThat(result.attempts().get(0).costUsd()).isEqualByComparingTo("0.000150");
        // (200,000 × 0.50 + 100 × 2.50) / 1M = 0.100250
        assertThat(result.attempts().get(1).costUsd()).isEqualByComparingTo("0.100250");
        assertThat(result.attempts()).extracting(Attempt::durationMs).containsExactly(1_500L, 1_500L);

        assertThat(result.totals().inputTokens()).isEqualTo(201_000);
        assertThat(result.totals().outputTokens()).isEqualTo(200);
        assertThat(result.totals().costUsd()).isEqualByComparingTo("0.100400");
        assertThat(result.totals().durationMs()).isEqualTo(3_000);
    }

    @Test
    void aClaudeFailureOnTheFirstAttemptFailsTheJob() {
        claude.fail(new ClaudeException("Claude is unavailable"));

        assertThatThrownBy(() -> service.summarize(SummaryRequest.of(TEXT, FIVE_SHORT)))
                .isInstanceOf(ClaudeException.class)
                .hasMessage("Claude is unavailable");
    }

    @Test
    void aClaudeFailureLaterReturnsTheBestAttemptSoFarWithANote() {
        claude.reply(TWO_PROBLEMS, ONE_PROBLEM).fail(new ClaudeException("Claude is unavailable"));

        SummaryResult result = service.summarize(SummaryRequest.of(TEXT, FIVE_SHORT));

        assertThat(result.compliant()).isFalse();
        assertThat(result.bestAttempt()).isEqualTo(2);
        assertThat(result.summary()).isEqualTo(ONE_PROBLEM);
        assertThat(result.attempts()).hasSize(2);
        assertThat(result.interruption())
                .isEqualTo("Claude stopped responding during attempt 3: Claude is unavailable");
        assertThat(claude.requests()).hasSize(3);
    }

    @Test
    void aNormalRunHasNoInterruption() {
        claude.reply(GOOD);

        assertThat(service.summarize(SummaryRequest.of(TEXT, FIVE_SHORT)).interruption()).isNull();
    }

    @Test
    void requestNeedsTextAndAPositiveAttemptLimit() {
        assertThatThrownBy(() -> SummaryRequest.of("  ", FIVE_SHORT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("There is no text to summarize.");
        assertThatThrownBy(() -> new SummaryRequest(TEXT, FIVE_SHORT, 0, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("maxAttempts must be at least 1, was 0.");
    }

    @Test
    void refusesMoreAttemptsThanTheLimitBeforeCallingClaude() {
        SummaryRequest tooMany = new SummaryRequest(TEXT, FIVE_SHORT, 11, null);

        assertThatThrownBy(() -> service.summarize(tooMany))
                .isInstanceOfSatisfying(InputException.class,
                        e -> assertThat(e.kind()).isEqualTo(InputException.Kind.EMPTY))
                .hasMessage("At most 10 attempts are allowed (summarizer.max-attempts-limit); 11 were asked for.");
        assertThat(claude.requests()).isEmpty();
    }

    @Test
    void allowsExactlyTheLimit() {
        claude.reply(GOOD);

        assertThat(service.summarize(new SummaryRequest(TEXT, FIVE_SHORT, 10, null)).compliant()).isTrue();
    }
}
