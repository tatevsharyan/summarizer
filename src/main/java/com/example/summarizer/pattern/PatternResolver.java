package com.example.summarizer.pattern;

import org.springframework.stereotype.Component;

/**
 * Builds the pattern for one request from a preset name and/or inline rules. Inline rules
 * replace the preset's rule of the same type and keep the preset's other rules.
 */
@Component
public class PatternResolver {

    private final PresetRegistry presets;

    public PatternResolver(PresetRegistry presets) {
        this.presets = presets;
    }

    /**
     * @param presetName a configured preset, or {@code null}/blank for none
     * @param inline     inline rules, or {@code null} for none
     * @throws InvalidPatternException when the preset is unknown, a rule is invalid, or the
     *                                 result has no rules at all
     */
    public Pattern resolve(String presetName, PatternSpec inline) {
        PatternSpec base = presetName == null || presetName.isBlank()
                ? PatternSpec.EMPTY
                : presets.get(presetName.strip());
        PatternSpec merged = base.overriddenBy(inline);
        if (merged.isEmpty()) {
            throw new InvalidPatternException(
                    "No rules given. Choose a preset (" + String.join(", ", presets.names())
                            + ") or set at least one rule.");
        }
        return merged.toPattern();
    }
}
