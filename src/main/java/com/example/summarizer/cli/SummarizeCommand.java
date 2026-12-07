package com.example.summarizer.cli;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import org.springframework.stereotype.Component;

import com.example.summarizer.extract.InputException;
import com.example.summarizer.extract.TextExtractor;
import com.example.summarizer.llm.ClaudeException;
import com.example.summarizer.loop.SummarizationService;
import com.example.summarizer.loop.SummaryRequest;
import com.example.summarizer.loop.SummaryResult;
import com.example.summarizer.pattern.InvalidPatternException;
import com.example.summarizer.pattern.Pattern;
import com.example.summarizer.pattern.PatternResolver;
import com.example.summarizer.rules.Violation;

import tools.jackson.databind.json.JsonMapper;

/**
 * {@code summarizer summarize}: reads the input, runs the attempt loop and prints the result.
 * The summary (or the JSON) goes to {@code out}; the status line, problems and errors go to
 * {@code err}, so {@code > summary.txt} captures only the summary.
 */
@Component
public class SummarizeCommand {

    public static final int EXIT_COMPLIANT = 0;
    public static final int EXIT_BAD_INPUT = 1;
    public static final int EXIT_NOT_COMPLIANT = 2;
    public static final int EXIT_CLAUDE_ERROR = 3;

    private final PatternResolver patterns;
    private final TextExtractor extractor;
    private final SummarizationService service;
    private final JsonMapper json;

    public SummarizeCommand(PatternResolver patterns, TextExtractor extractor,
                            SummarizationService service, JsonMapper json) {
        this.patterns = patterns;
        this.extractor = extractor;
        this.service = service;
        this.json = json;
    }

    /** @return the process exit code */
    public int run(CliArguments args, InputStream stdin, PrintStream out, PrintStream err) {
        SummaryResult result;
        try {
            // The pattern first: a typo in a preset name should not wait for a large file to be read.
            Pattern pattern = patterns.resolve(args.preset(), args.rules());
            String text = args.file() == null ? extractor.fromStdin(stdin) : readFile(args.file());
            result = service.summarize(new SummaryRequest(text, pattern, args.maxAttempts(), args.model()));
        } catch (InvalidPatternException | InputException e) {
            err.println("Error: " + e.getMessage());
            return EXIT_BAD_INPUT;
        } catch (ClaudeException e) {
            err.println("Claude API error: " + e.getMessage());
            return EXIT_CLAUDE_ERROR;
        }

        if (args.json()) {
            out.println(json.writerWithDefaultPrettyPrinter().writeValueAsString(result));
        } else {
            out.println(result.summary());
            err.println(statusLine(result));
            for (Violation violation : result.violations()) {
                err.println("  - " + violation.message());
            }
            if (result.interruption() != null) {
                err.println("Note: " + result.interruption());
            }
        }
        return result.compliant() ? EXIT_COMPLIANT : EXIT_NOT_COMPLIANT;
    }

    private String readFile(String file) {
        Path path = Path.of(file);
        if (!Files.exists(path)) {
            throw new InputException(InputException.Kind.EMPTY, "No such file: \"" + file + "\".");
        }
        if (Files.isDirectory(path)) {
            throw new InputException(InputException.Kind.EMPTY, "\"" + file + "\" is a directory, not a file.");
        }
        try {
            extractor.checkFileSize(file, Files.size(path)); // before reading it into memory
            return extractor.fromFile(file, Files.readAllBytes(path));
        } catch (IOException e) {
            throw new InputException(InputException.Kind.UNREADABLE,
                    "Cannot read \"" + file + "\": " + e.getMessage(), e);
        }
    }

    /**
     * For example {@code ✓ compliant · 2 attempts · 1,234 tokens · $0.0004 · 3.1s}, or
     * {@code ✗ not compliant · best of 5 attempts: #3 · ...}.
     */
    static String statusLine(SummaryResult result) {
        int attempts = result.attempts().size();
        String outcome = result.compliant()
                ? "✓ compliant · " + attempts + (attempts == 1 ? " attempt" : " attempts")
                : "✗ not compliant · best of " + attempts + (attempts == 1 ? " attempt" : " attempts")
                        + ": #" + result.bestAttempt();
        SummaryResult.Totals totals = result.totals();
        return String.format(Locale.US, "%s · %,d tokens · %s · %.1fs",
                outcome,
                totals.inputTokens() + totals.outputTokens(),
                dollars(totals.costUsd()),
                totals.durationMs() / 1000.0);
    }

    private static String dollars(BigDecimal cost) {
        if (cost.signum() > 0 && cost.compareTo(new BigDecimal("0.0001")) < 0) {
            return "<$0.0001";
        }
        return String.format(Locale.US, "$%.4f", cost);
    }
}
