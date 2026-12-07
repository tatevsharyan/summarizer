package com.example.summarizer.api;

import java.io.IOException;
import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.example.summarizer.extract.InputException;
import com.example.summarizer.extract.TextExtractor;
import com.example.summarizer.loop.SummarizationService;
import com.example.summarizer.loop.SummaryRequest;
import com.example.summarizer.loop.SummaryResult;
import com.example.summarizer.pattern.InvalidPatternException;
import com.example.summarizer.pattern.Pattern;
import com.example.summarizer.pattern.PatternResolver;
import com.example.summarizer.pattern.PatternSpec;
import com.example.summarizer.pattern.PresetRegistry;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * The REST API. No login: it is meant for local use, and binds to 127.0.0.1 unless
 * {@code server.address} says otherwise. Errors are RFC 9457 problem details, see
 * {@link ApiErrorHandler}.
 */
@RestController
@RequestMapping("/api")
public class SummarizeController {

    /**
     * The body of {@code POST /api/summarize}.
     *
     * @param text        the text to summarize
     * @param preset      a preset name, optional
     * @param rules       inline rules in camelCase, e.g. {@code {"sentenceCount": {"exact": 3}}}, optional
     * @param maxAttempts overrides {@code summarizer.max-attempts}, optional
     * @param model       overrides {@code summarizer.model}, optional
     */
    public record SummarizeBody(String text, String preset, PatternSpec rules, Integer maxAttempts, String model) {
    }

    /** One entry of {@code GET /api/presets}. */
    public record PresetView(String name, PatternSpec rules, List<String> description) {
    }

    private final PatternResolver patterns;
    private final PresetRegistry presets;
    private final TextExtractor extractor;
    private final SummarizationService service;
    private final JsonMapper json;

    public SummarizeController(PatternResolver patterns, PresetRegistry presets, TextExtractor extractor,
                               SummarizationService service, JsonMapper json) {
        this.patterns = patterns;
        this.presets = presets;
        this.extractor = extractor;
        this.service = service;
        this.json = json;
    }

    @PostMapping(path = "/summarize", consumes = MediaType.APPLICATION_JSON_VALUE)
    public SummaryResult summarize(@RequestBody SummarizeBody body) {
        Pattern pattern = patterns.resolve(body.preset(), body.rules());
        String text = extractor.fromText(body.text());
        return service.summarize(new SummaryRequest(text, pattern, attempts(body.maxAttempts()), body.model()));
    }

    /**
     * @param rules the same JSON object as {@code rules} in {@link SummarizeBody}, as a form field
     */
    @PostMapping(path = "/summarize/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SummaryResult summarizeFile(@RequestParam("file") MultipartFile file,
                                       @RequestParam(required = false) String preset,
                                       @RequestParam(required = false) String rules,
                                       @RequestParam(required = false) Integer maxAttempts,
                                       @RequestParam(required = false) String model) throws IOException {
        // The pattern first, as in the CLI: a typo in a preset should not wait for the file to be parsed.
        Pattern pattern = patterns.resolve(preset, parseRules(rules));
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        extractor.checkFileSize(name, file.getSize());
        String text = extractor.fromFile(name, file.getBytes());
        return service.summarize(new SummaryRequest(text, pattern, attempts(maxAttempts), model));
    }

    @GetMapping("/presets")
    public List<PresetView> presets() {
        return presets.all().entrySet().stream()
                .map(e -> new PresetView(e.getKey(), e.getValue(), e.getValue().toPattern().describe()))
                .toList();
    }

    private PatternSpec parseRules(String rules) {
        if (rules == null || rules.isBlank()) {
            return null;
        }
        try {
            return json.readValue(rules, PatternSpec.class);
        } catch (JacksonException e) {
            throw new InvalidPatternException(ApiErrorHandler.describe(e, "The rules field"));
        }
    }

    private static Integer attempts(Integer maxAttempts) {
        if (maxAttempts != null && maxAttempts < 1) {
            throw new InputException(InputException.Kind.EMPTY,
                    "maxAttempts must be at least 1, was " + maxAttempts + ".");
        }
        return maxAttempts;
    }
}
