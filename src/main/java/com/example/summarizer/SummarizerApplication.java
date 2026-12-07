package com.example.summarizer;

import java.util.Arrays;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import com.example.summarizer.cli.Cli;

/**
 * One jar, two modes: {@code summarize [FILE | -] [options]} runs once and exits with a status
 * code; {@code serve} starts the REST service. See {@link com.example.summarizer.cli.CliArguments#USAGE}.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class SummarizerApplication {

    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("serve")) {
            Cli.serve(Arrays.copyOfRange(args, 1, args.length));
            return;
        }
        int exitCode;
        try {
            exitCode = Cli.run(args, System.in, System.out, System.err);
        } catch (RuntimeException | Error e) {
            e.printStackTrace();
            exitCode = 1;
        }
        // Exit explicitly: the HTTP client's threads would otherwise keep the JVM alive.
        System.exit(exitCode);
    }
}
