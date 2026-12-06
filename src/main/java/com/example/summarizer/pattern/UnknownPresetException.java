package com.example.summarizer.pattern;

import java.util.Collection;

/** A preset name that is not configured. */
public class UnknownPresetException extends InvalidPatternException {

    public UnknownPresetException(String name, Collection<String> known) {
        super("Unknown preset \"" + name + "\". Known presets: " + String.join(", ", known) + ".");
    }
}
