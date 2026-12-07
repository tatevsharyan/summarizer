package com.example.summarizer.cli;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.example.summarizer.pattern.BoundsSpec;
import com.example.summarizer.pattern.PatternSpec;

/**
 * The options of {@code summarize}, parsed without Spring so that a bad command line fails
 * before the application starts.
 *
 * @param file        the file to summarize, or {@code null} for standard input
 * @param preset      a preset name, or {@code null}
 * @param rules       inline rules, or {@code null} when none were given
 * @param maxAttempts overrides {@code summarizer.max-attempts}, or {@code null}
 * @param model       overrides {@code summarizer.model}, or {@code null}
 * @param json        print the full result as JSON instead of the summary and a status line
 * @param help        print usage and do nothing else
 */
public record CliArguments(
        String file,
        String preset,
        PatternSpec rules,
        Integer maxAttempts,
        String model,
        boolean json,
        boolean help) {

    public static final String USAGE = """
            Usage:
              summarizer summarize [FILE | -] [options]   Summarize a file, or standard input
              summarizer serve [--server.port=8080]       Start the REST service

            FILE is a .txt, .md, .pdf or .docx file. Without FILE, or with "-", the text is
            read from standard input as UTF-8.

            Pattern: a preset, rules, or both. A rule replaces the preset's rule of the same kind.
              --preset NAME                  A preset from application.yml, e.g. five-short
              --sentences N                  Exactly N sentences
              --max-words-per-sentence N     At most N words in each sentence
              --max-words N                  At most N words in total
              --max-chars N                  At most N characters in total

            Options:
              --max-attempts N               Give up after N attempts (default and upper limit
                                             in application.yml: 5 and 10)
              --model ID                     Claude model to use, e.g. claude-haiku-5-5
              --json                         Print the full result as JSON
              -h, --help                     Show this help

            The summary goes to standard output; the status line and problems go to standard error.

            Exit codes: 0 compliant, 1 bad input or options, 2 best attempt not compliant,
                        3 Claude API error on the first attempt.
            """;

    /** @throws UsageException for an unknown option, a missing or bad value, or a repeated option */
    public static CliArguments parse(List<String> args) {
        String file = null;
        boolean fileGiven = false;
        String preset = null;
        BoundsSpec sentences = null;
        BoundsSpec wordsPerSentence = null;
        BoundsSpec words = null;
        BoundsSpec chars = null;
        Integer maxAttempts = null;
        String model = null;
        boolean json = false;
        boolean help = false;
        Set<String> seen = new HashSet<>();

        for (int i = 0; i < args.size(); i++) {
            String arg = args.get(i);
            if (arg.equals("-h") || arg.equals("--help")) {
                help = true;
                continue;
            }
            if (!arg.startsWith("-") || arg.equals("-")) {
                if (fileGiven) {
                    throw new UsageException("Only one file can be summarized at a time; got \""
                            + (file == null ? "-" : file) + "\" and \"" + arg + "\".");
                }
                fileGiven = true;
                file = arg.equals("-") ? null : arg;
                continue;
            }
            if (!arg.startsWith("--")) {
                throw new UsageException("Unknown option \"" + arg + "\".");
            }

            // --name value, or --name=value
            int eq = arg.indexOf('=');
            String name = eq < 0 ? arg : arg.substring(0, eq);
            String inlineValue = eq < 0 ? null : arg.substring(eq + 1);
            if (name.equals("--json")) {
                if (inlineValue != null) {
                    throw new UsageException("--json takes no value.");
                }
                json = true;
                continue;
            }
            if (!isValued(name)) {
                throw new UsageException("Unknown option \"" + name + "\".");
            }
            if (!seen.add(name)) {
                throw new UsageException(name + " is given more than once.");
            }
            String value;
            if (inlineValue != null) {
                value = inlineValue;
            } else if (i + 1 < args.size()) {
                value = args.get(++i);
            } else {
                throw new UsageException(name + " needs a value.");
            }
            if (value.isBlank()) {
                throw new UsageException(name + " needs a value.");
            }

            switch (name) {
                case "--preset" -> preset = value.strip();
                case "--model" -> model = value.strip();
                case "--sentences" -> sentences = BoundsSpec.exactly(number(name, value));
                case "--max-words-per-sentence" -> wordsPerSentence = BoundsSpec.atMost(number(name, value));
                case "--max-words" -> words = BoundsSpec.atMost(number(name, value));
                case "--max-chars" -> chars = BoundsSpec.atMost(number(name, value));
                case "--max-attempts" -> {
                    maxAttempts = number(name, value);
                    if (maxAttempts < 1) {
                        throw new UsageException("--max-attempts must be at least 1, was " + maxAttempts + ".");
                    }
                }
                default -> throw new IllegalStateException(name);
            }
        }

        PatternSpec rules = new PatternSpec(sentences, wordsPerSentence, words, chars);
        return new CliArguments(file, preset, rules.isEmpty() ? null : rules, maxAttempts, model, json, help);
    }

    private static boolean isValued(String name) {
        return switch (name) {
            case "--preset", "--model", "--sentences", "--max-words-per-sentence",
                 "--max-words", "--max-chars", "--max-attempts" -> true;
            default -> false;
        };
    }

    private static int number(String name, String value) {
        try {
            return Integer.parseInt(value.strip());
        } catch (NumberFormatException e) {
            throw new UsageException(name + " needs a whole number, got \"" + value + "\".");
        }
    }
}
