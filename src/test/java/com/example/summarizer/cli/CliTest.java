package com.example.summarizer.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

/** The paths that end before Spring starts. */
class CliTest {

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    private int run(String... args) {
        return Cli.run(args, new ByteArrayInputStream(new byte[0]),
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    private String out() {
        return out.toString(StandardCharsets.UTF_8);
    }

    private String err() {
        return err.toString(StandardCharsets.UTF_8);
    }

    @Test
    void noArgumentsPrintsUsageToStderrAndFails() {
        assertThat(run()).isEqualTo(1);
        assertThat(out()).isEmpty();
        assertThat(err()).isEqualTo(CliArguments.USAGE);
    }

    @Test
    void helpPrintsUsageToStdout() {
        for (String help : new String[] {"--help", "-h", "help"}) {
            out.reset();
            assertThat(run(help)).isZero();
            assertThat(out()).isEqualTo(CliArguments.USAGE);
        }
    }

    @Test
    void summarizeHelpPrintsUsage() {
        assertThat(run("summarize", "--preset", "tweet", "--help")).isZero();
        assertThat(out()).isEqualTo(CliArguments.USAGE);
    }

    @Test
    void anUnknownCommandFails() {
        assertThat(run("summarise")).isEqualTo(1);
        assertThat(err()).startsWith("Unknown command \"summarise\". Use \"summarize\" or \"serve\".");
    }

    @Test
    void aBadOptionFailsWithAHint() {
        assertThat(run("summarize", "--max-words", "many")).isEqualTo(1);
        assertThat(err()).isEqualTo("""
                Error: --max-words needs a whole number, got "many".
                Run "summarizer --help" for usage.
                """);
        assertThat(out()).isEmpty();
    }
}
