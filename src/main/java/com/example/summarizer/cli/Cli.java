package com.example.summarizer.cli;

import java.io.InputStream;
import java.io.PrintStream;
import java.util.List;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.ConfigurableApplicationContext;

import com.example.summarizer.SummarizerApplication;

/**
 * Picks the mode from the first argument. {@code summarize} starts Spring without a web server,
 * runs once and returns an exit code; {@code serve} starts the REST service.
 */
public final class Cli {

    /** Spring profile for the one-shot command: logs go to standard error, briefly. */
    public static final String CLI_PROFILE = "cli";

    private Cli() {
    }

    /** Starts the REST service and returns while it keeps running. */
    public static void serve(String[] springArgs) {
        SpringApplication.run(SummarizerApplication.class, springArgs);
    }

    /**
     * Runs {@code summarize} or prints usage.
     *
     * @return the process exit code
     */
    public static int run(String[] args, InputStream in, PrintStream out, PrintStream err) {
        if (args.length == 0) {
            err.print(CliArguments.USAGE);
            return SummarizeCommand.EXIT_BAD_INPUT;
        }
        switch (args[0]) {
            case "-h", "--help", "help" -> {
                out.print(CliArguments.USAGE);
                return SummarizeCommand.EXIT_COMPLIANT;
            }
            case "summarize" -> {
                // handled below
            }
            default -> {
                err.println("Unknown command \"" + args[0] + "\". Use \"summarize\" or \"serve\".");
                err.println();
                err.print(CliArguments.USAGE);
                return SummarizeCommand.EXIT_BAD_INPUT;
            }
        }

        CliArguments parsed;
        try {
            parsed = CliArguments.parse(List.of(args).subList(1, args.length));
        } catch (UsageException e) {
            err.println("Error: " + e.getMessage());
            err.println("Run \"summarizer --help\" for usage.");
            return SummarizeCommand.EXIT_BAD_INPUT;
        }
        if (parsed.help()) {
            out.print(CliArguments.USAGE);
            return SummarizeCommand.EXIT_COMPLIANT;
        }

        SpringApplication app = new SpringApplication(SummarizerApplication.class);
        app.setWebApplicationType(WebApplicationType.NONE);
        app.setLogStartupInfo(false);
        app.setAdditionalProfiles(CLI_PROFILE);
        ConfigurableApplicationContext context;
        try {
            // No arguments for Spring: "--model=x" is a summarize option here, not a property.
            context = app.run();
        } catch (RuntimeException e) {
            // Spring has already logged why (for example an invalid setting in application.yml).
            err.println("Error: the summarizer could not start: " + e.getMessage());
            return SummarizeCommand.EXIT_BAD_INPUT;
        }
        try (context) {
            return context.getBean(SummarizeCommand.class).run(parsed, in, out, err);
        }
    }
}
