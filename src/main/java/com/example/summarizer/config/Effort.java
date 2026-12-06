package com.example.summarizer.config;

/** How much internal reasoning Claude does per request; higher costs more output tokens. */
public enum Effort {
    LOW, MEDIUM, HIGH, XHIGH, MAX
}
