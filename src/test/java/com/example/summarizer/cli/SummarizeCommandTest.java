package com.example.summarizer.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

import com.example.summarizer.MutableClock;
import com.example.summarizer.config.Effort;
import com.example.summarizer.config.SummarizerProperties;
import com.example.summarizer.config.SummarizerProperties.Pricing;
import com.example.summarizer.config.SummarizerProperties.Rate;
import com.example.summarizer.extract.TextExtractor;
import com.example.summarizer.llm.ClaudeException;
import com.example.summarizer.llm.ClaudeReply;
import com.example.summarizer.llm.FakeClaudeClient;
import com.example.summarizer.llm.PromptBuilder;
import com.example.summarizer.loop.Attempt;
import com.example.summarizer.loop.CostCalculator;
import com.example.summarizer.loop.SummarizationService;
import com.example.summarizer.loop.SummaryResult;
import com.example.summarizer.pattern.BoundsSpec;
import com.example.summarizer.pattern.PatternResolver;
import com.example.summarizer.pattern.PatternSpec;
import com.example.summarizer.pattern.PresetRegistry;
import com.example.summarizer.text.TextSplitter;
import com.example.summarizer.validate.Validator;

import tools.jackson.core.StreamWriteFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class SummarizeCommandTest {

    private static final String GOOD = "Cats are pets. They hunt mice. They sleep a lot. They purr. People love cats.";
    /** Only 4 sentences. */
    private static final String FOUR = "Cats are pets. They hunt mice. They sleep a lot. They purr.";

    private final SummarizerProperties properties = new SummarizerProperties(
            "claude-haiku-5-5", Effort.MEDIUM, 2, 10, 1_000, DataSize.ofKilobytes(10),
            new Pricing(100_000,
                    new Rate(new BigDecimal("0.10"), new BigDecimal("0.50")),
                    new Rate(new BigDecimal("0.50"), new BigDecimal("2.50"))),
            Map.of("five-short", new PatternSpec(BoundsSpec.exactly(5), BoundsSpec.atMost(10), null, null),
                    "tweet", new PatternSpec(null, null, null, BoundsSpec.atMost(280))));

    private final MutableClock clock = new MutableClock();
    private final FakeClaudeClient claude = new FakeClaudeClient().taking(clock, 1_500);
    private final JsonMapper json = JsonMapper.builder()
            .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN)
            .build();
    private final SummarizeCommand command = new SummarizeCommand(
            new PatternResolver(new PresetRegistry(properties)),
            new TextExtractor(properties),
            new SummarizationService(claude, new PromptBuilder(), new Validator(new TextSplitter()),
                    new CostCalculator(properties), properties, clock),
            json);

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    @TempDir
    Path dir;

    private int run(InputStream stdin, String... args) {
        return command.run(CliArguments.parse(List.of(args)), stdin,
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    private int run(String... args) {
        return run(new ByteArrayInputStream(new byte[0]), args);
    }

    private static InputStream stdin(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    private String file(String name, String content) throws IOException {
        return Files.writeString(dir.resolve(name), content).toString();
    }

    private String out() {
        return out.toString(StandardCharsets.UTF_8);
    }

    private String err() {
        return err.toString(StandardCharsets.UTF_8);
    }

    @Test
    void printsACompliantSummaryAndItsStatusAndExitsZero() throws IOException {
        claude.reply(GOOD);

        int exit = run(file("cats.txt", "An article about cats."), "--preset", "five-short");

        assertThat(exit).isEqualTo(SummarizeCommand.EXIT_COMPLIANT);
        assertThat(out()).isEqualTo(GOOD + "\n");
        // 1,000 + 100 tokens; $0.00015 rounds up; one 1.5 s call.
        assertThat(err()).isEqualTo("✓ compliant · 1 attempt · 1,100 tokens · $0.0002 · 1.5s\n");
        assertThat(claude.lastRequest().messages().getFirst().text()).contains("An article about cats.");
    }

    @Test
    void readsStandardInputWhenNoFileIsGiven() {
        claude.reply(GOOD);

        assertThat(run(stdin("Text from a pipe."), "--preset", "five-short")).isZero();
        assertThat(claude.lastRequest().messages().getFirst().text()).contains("Text from a pipe.");
    }

    @Test
    void notCompliantPrintsTheBestAttemptItsProblemsAndExitsTwo() {
        claude.reply(FOUR, FOUR);

        int exit = run(stdin("Some text."), "--preset", "five-short");

        assertThat(exit).isEqualTo(SummarizeCommand.EXIT_NOT_COMPLIANT);
        assertThat(out()).isEqualTo(FOUR + "\n");
        assertThat(err()).isEqualTo("""
                ✗ not compliant · best of 2 attempts: #2 · 2,200 tokens · $0.0003 · 3.0s
                  - The summary has 4 sentences; expected exactly 5.
                """);
    }

    @Test
    void aClaudeFailureAfterTheFirstAttemptPrintsTheNoteAndExitsTwo() {
        claude.reply(FOUR).fail(new ClaudeException("Anthropic is overloaded (529)."));

        assertThat(run(stdin("Some text."), "--preset", "five-short")).isEqualTo(2);
        assertThat(out()).isEqualTo(FOUR + "\n");
        assertThat(err()).endsWith(
                "Note: Claude stopped responding during attempt 2: Anthropic is overloaded (529).\n");
    }

    @Test
    void aClaudeFailureOnTheFirstAttemptExitsThree() {
        claude.fail(new ClaudeException("Anthropic rejected the credentials (401)."));

        assertThat(run(stdin("Some text."), "--preset", "five-short")).isEqualTo(SummarizeCommand.EXIT_CLAUDE_ERROR);
        assertThat(out()).isEmpty();
        assertThat(err()).isEqualTo("Claude API error: Anthropic rejected the credentials (401).\n");
    }

    @Test
    void noRulesExitsOneAndListsThePresets() {
        assertThat(run(stdin("Some text."))).isEqualTo(SummarizeCommand.EXIT_BAD_INPUT);
        assertThat(err()).isEqualTo(
                "Error: No rules given. Choose a preset (five-short, tweet) or set at least one rule.\n");
        assertThat(claude.requests()).isEmpty();
    }

    @Test
    void theUnknownPresetIsReportedBeforeStandardInputIsRead() throws IOException {
        InputStream untouched = stdin("Some text.");

        assertThat(run(untouched, "--preset", "five")).isEqualTo(1);
        assertThat(err()).startsWith("Error: Unknown preset \"five\".");
        assertThat(untouched.readAllBytes()).isNotEmpty();
    }

    @Test
    void anInvalidRuleExitsOne() {
        assertThat(run(stdin("Some text."), "--max-chars", "0")).isEqualTo(1);
        assertThat(err()).startsWith("Error: totalChars: ");
    }

    @Test
    void inputProblemsExitOne() throws IOException {
        assertThat(run("--preset", "tweet", dir.resolve("missing.txt").toString())).isEqualTo(1);
        assertThat(err()).isEqualTo("Error: No such file: \"" + dir.resolve("missing.txt") + "\".\n");

        err.reset();
        assertThat(run("--preset", "tweet", dir.toString())).isEqualTo(1);
        assertThat(err()).isEqualTo("Error: \"" + dir + "\" is a directory, not a file.\n");

        err.reset();
        String csv = file("data.csv", "a,b");
        assertThat(run("--preset", "tweet", csv)).isEqualTo(1);
        assertThat(err()).contains("supported files are .txt, .md, .pdf and .docx.");

        err.reset();
        assertThat(run(stdin("   "), "--preset", "tweet")).isEqualTo(1);
        assertThat(err()).isEqualTo("Error: Standard input has no text to summarize.\n");

        assertThat(claude.requests()).isEmpty();
    }

    @Test
    void aFileOverTheSizeLimitIsRejectedBeforeItIsRead() throws IOException {
        String big = file("big.txt", "word ".repeat(3_000)); // 15,000 bytes; the limit is 10 KB

        assertThat(run("--preset", "tweet", big)).isEqualTo(1);
        assertThat(err()).isEqualTo("Error: \"" + big + "\" is 15000 bytes; the limit is 10240 bytes"
                + " (summarizer.max-file-size).\n");
    }

    @Test
    void inlineRulesMaxAttemptsAndModelReachTheLoop() {
        claude.reply("One. Two. Three.");

        int exit = run(stdin("Some text."), "--preset", "five-short", "--sentences", "3",
                "--max-attempts", "1", "--model", "claude-sonnet-5-5");

        assertThat(exit).isZero(); // 3 sentences now pass; the preset's 10-word limit still applies
        assertThat(claude.lastRequest().model()).isEqualTo("claude-sonnet-5-5");
        assertThat(claude.lastRequest().system())
                .contains("exactly 3 sentences")
                .contains("at most 10 words");
    }

    @Test
    void moreAttemptsThanTheLimitExitsOne() {
        assertThat(run(stdin("Some text."), "--preset", "tweet", "--max-attempts", "11")).isEqualTo(1);
        assertThat(err()).isEqualTo(
                "Error: At most 10 attempts are allowed (summarizer.max-attempts-limit); 11 were asked for.\n");
        assertThat(claude.requests()).isEmpty();
    }

    @Test
    void jsonPrintsTheWholeResultAndKeepsTheExitCode() {
        claude.reply(new ClaudeReply(FOUR, 1, 1)).reply(new ClaudeReply(FOUR, 1, 1));

        int exit = run(stdin("Some text."), "--preset", "five-short", "--json");

        assertThat(exit).isEqualTo(2);
        assertThat(err()).isEmpty();
        JsonNode result = json.readTree(out());
        assertThat(result.get("summary").asString()).isEqualTo(FOUR);
        assertThat(result.get("compliant").asBoolean()).isFalse();
        assertThat(result.get("bestAttempt").asInt()).isEqualTo(2);
        assertThat(result.get("model").asString()).isEqualTo("claude-haiku-5-5");
        assertThat(result.get("interruption").isNull()).isTrue();
        assertThat(result.get("violations").get(0).get("message").asString())
                .isEqualTo("The summary has 4 sentences; expected exactly 5.");
        assertThat(result.get("attempts")).hasSize(2);
        assertThat(result.get("attempts").get(0).get("durationMs").asLong()).isEqualTo(1_500);
        assertThat(result.get("totals").get("inputTokens").asLong()).isEqualTo(2);
        // 1 input + 1 output token per attempt, rounded to 6 decimals: plain, never 1E-6.
        assertThat(result.get("totals").get("costUsd").decimalValue()).isEqualByComparingTo("0.000002");
        assertThat(out()).contains("\"costUsd\" : 0.000001,").doesNotContain("E-");
    }

    @Test
    void statusLineShowsTinyCostsAsBelowOneHundredthOfACent() {
        SummaryResult result = new SummaryResult("Hi.", true, List.of(), 1, "m",
                List.of(new Attempt(1, "Hi.", List.of(), 1, 1, new BigDecimal("0.000001"), 900)),
                new SummaryResult.Totals(1, 1, new BigDecimal("0.000001"), 900), null);

        assertThat(SummarizeCommand.statusLine(result))
                .isEqualTo("✓ compliant · 1 attempt · 2 tokens · <$0.0001 · 0.9s");
    }
}
