package com.example.summarizer.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.example.summarizer.pattern.BoundsSpec;
import com.example.summarizer.pattern.PatternSpec;

class CliArgumentsTest {

    private static CliArguments parse(String... args) {
        return CliArguments.parse(List.of(args));
    }

    @Test
    void noArgumentsMeansStandardInputAndNoRules() {
        CliArguments args = parse();

        assertThat(args.file()).isNull();
        assertThat(args.preset()).isNull();
        assertThat(args.rules()).isNull();
        assertThat(args.maxAttempts()).isNull();
        assertThat(args.model()).isNull();
        assertThat(args.json()).isFalse();
        assertThat(args.help()).isFalse();
    }

    @Test
    void aDashMeansStandardInput() {
        assertThat(parse("-", "--preset", "tweet").file()).isNull();
    }

    @Test
    void readsEveryOption() {
        CliArguments args = parse("notes.md", "--preset", "five-short", "--sentences", "3",
                "--max-words-per-sentence", "12", "--max-words", "40", "--max-chars", "300",
                "--max-attempts", "2", "--model", "claude-sonnet-5-5", "--json");

        assertThat(args.file()).isEqualTo("notes.md");
        assertThat(args.preset()).isEqualTo("five-short");
        assertThat(args.rules()).isEqualTo(new PatternSpec(BoundsSpec.exactly(3), BoundsSpec.atMost(12),
                BoundsSpec.atMost(40), BoundsSpec.atMost(300)));
        assertThat(args.maxAttempts()).isEqualTo(2);
        assertThat(args.model()).isEqualTo("claude-sonnet-5-5");
        assertThat(args.json()).isTrue();
    }

    @Test
    void acceptsNameEqualsValueAndOptionsBeforeTheFile() {
        CliArguments args = parse("--sentences=4", "--model=claude-haiku-5-5", "report.pdf");

        assertThat(args.file()).isEqualTo("report.pdf");
        assertThat(args.rules()).isEqualTo(new PatternSpec(BoundsSpec.exactly(4), null, null, null));
        assertThat(args.model()).isEqualTo("claude-haiku-5-5");
    }

    @Test
    void helpWinsOverEverythingElse() {
        assertThat(parse("--preset", "tweet", "-h").help()).isTrue();
        assertThat(parse("--help").help()).isTrue();
    }

    @Test
    void rejectsUnknownOptions() {
        assertThatThrownBy(() -> parse("--sentence", "3"))
                .isInstanceOf(UsageException.class)
                .hasMessage("Unknown option \"--sentence\".");
        assertThatThrownBy(() -> parse("-x"))
                .isInstanceOf(UsageException.class)
                .hasMessage("Unknown option \"-x\".");
    }

    @Test
    void rejectsAMissingOrBlankValue() {
        assertThatThrownBy(() -> parse("--preset"))
                .isInstanceOf(UsageException.class)
                .hasMessage("--preset needs a value.");
        assertThatThrownBy(() -> parse("--model="))
                .isInstanceOf(UsageException.class)
                .hasMessage("--model needs a value.");
    }

    @Test
    void rejectsANumberThatIsNotOne() {
        assertThatThrownBy(() -> parse("--max-words", "ten"))
                .isInstanceOf(UsageException.class)
                .hasMessage("--max-words needs a whole number, got \"ten\".");
    }

    @Test
    void rejectsFewerThanOneAttempt() {
        assertThatThrownBy(() -> parse("--max-attempts", "0"))
                .isInstanceOf(UsageException.class)
                .hasMessage("--max-attempts must be at least 1, was 0.");
    }

    @Test
    void rejectsAnOptionGivenTwice() {
        assertThatThrownBy(() -> parse("--sentences", "3", "--sentences=4"))
                .isInstanceOf(UsageException.class)
                .hasMessage("--sentences is given more than once.");
    }

    @Test
    void rejectsTwoFiles() {
        assertThatThrownBy(() -> parse("a.txt", "-"))
                .isInstanceOf(UsageException.class)
                .hasMessage("Only one file can be summarized at a time; got \"a.txt\" and \"-\".");
    }

    @Test
    void rejectsAValueForJson() {
        assertThatThrownBy(() -> parse("--json=yes"))
                .isInstanceOf(UsageException.class)
                .hasMessage("--json takes no value.");
    }

    @Test
    void leavesRuleLimitsToThePatternChecks() {
        // A negative limit parses; PatternSpec.toPattern() rejects it with the rule's name.
        assertThat(parse("--max-chars", "-5").rules().totalChars()).isEqualTo(BoundsSpec.atMost(-5));
    }
}
