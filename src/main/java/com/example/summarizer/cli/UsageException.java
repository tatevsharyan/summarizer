package com.example.summarizer.cli;

/** A command line that cannot be understood. Exit code 1. */
public class UsageException extends RuntimeException {

    public UsageException(String message) {
        super(message);
    }
}
