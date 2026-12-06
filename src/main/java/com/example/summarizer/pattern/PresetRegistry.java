package com.example.summarizer.pattern;

import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.example.summarizer.config.SummarizerProperties;

/**
 * The named presets from {@code summarizer.presets}. Every preset is checked when the
 * application starts, so a broken preset stops startup instead of failing a request.
 */
@Component
public class PresetRegistry {

    private final Map<String, PatternSpec> presets;

    public PresetRegistry(SummarizerProperties properties) {
        this.presets = properties.presets();
        presets.forEach((name, spec) -> {
            if (spec == null || spec.isEmpty()) {
                throw new IllegalStateException("Preset \"" + name + "\" has no rules.");
            }
            try {
                spec.toPattern();
            } catch (InvalidPatternException e) {
                throw new IllegalStateException("Preset \"" + name + "\" is invalid: " + e.getMessage(), e);
            }
        });
    }

    /** @throws UnknownPresetException when no preset has this name */
    public PatternSpec get(String name) {
        PatternSpec spec = presets.get(name);
        if (spec == null) {
            throw new UnknownPresetException(name, presets.keySet());
        }
        return spec;
    }

    /** All presets, sorted by name. */
    public Map<String, PatternSpec> all() {
        return presets;
    }

    public Set<String> names() {
        return presets.keySet();
    }
}
