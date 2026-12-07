package com.example.summarizer;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.example.summarizer.cli.SummarizeCommand;
import com.example.summarizer.config.Effort;
import com.example.summarizer.config.SummarizerProperties;
import com.example.summarizer.llm.AnthropicClaudeClient;
import com.example.summarizer.llm.ClaudeClient;
import com.example.summarizer.llm.FakeClaudeClient;
import com.example.summarizer.loop.SummarizationService;
import com.example.summarizer.loop.SummaryRequest;
import com.example.summarizer.loop.SummaryResult;
import com.example.summarizer.pattern.PatternResolver;
import com.example.summarizer.pattern.PresetRegistry;
import com.example.summarizer.validate.Validator;

import tools.jackson.databind.json.JsonMapper;

/** Starts the real application with the real application.yml and a fake Claude. */
@SpringBootTest
class SummarizerApplicationTest {

    @TestConfiguration
    static class FakeClaude {
        @Bean
        @Primary
        ClaudeClient fakeClaudeClient() {
            return new FakeClaudeClient().reply(
                    "Cats are pets. They hunt mice. They sleep a lot. They purr. People love cats.");
        }
    }

    @Autowired
    private SummarizationService service;

    @Autowired
    private Validator validator;

    @Autowired
    private SummarizerProperties properties;

    @Autowired
    private PresetRegistry presets;

    @Autowired
    private PatternResolver resolver;

    @Autowired
    private List<ClaudeClient> claudeClients;

    @Autowired
    private JsonMapper json;

    @Autowired
    private SummarizeCommand summarizeCommand;

    @Test
    void contextStartsAndWiresTheValidator() {
        assertThat(validator).isNotNull();
    }

    @Test
    void theRealClientIsRegisteredAndStartsWithoutCredentials() {
        assertThat(claudeClients).hasAtLeastOneElementOfType(AnthropicClaudeClient.class);
    }

    @Test
    void defaultsFromApplicationYml() {
        assertThat(properties.model()).isEqualTo("claude-haiku-5-5");
        assertThat(properties.effort()).isEqualTo(Effort.MEDIUM);
        assertThat(properties.maxAttempts()).isEqualTo(5);
        assertThat(properties.maxAttemptsLimit()).isEqualTo(10);
        assertThat(properties.maxInputChars()).isEqualTo(400_000);
        assertThat(properties.pricing().longPromptThresholdTokens()).isEqualTo(100_000);
        assertThat(properties.pricing().standard().input()).isEqualByComparingTo("0.10");
        assertThat(properties.pricing().standard().output()).isEqualByComparingTo("0.50");
        assertThat(properties.pricing().longPrompt().input()).isEqualByComparingTo("0.50");
        assertThat(properties.pricing().longPrompt().output()).isEqualByComparingTo("2.50");
    }

    @Test
    void configuredPresetsResolve() {
        assertThat(presets.names()).containsExactly("five-short", "one-liner", "tweet");
        assertThat(resolver.resolve("five-short", null).describe()).containsExactly(
                "The summary has exactly 5 sentences.",
                "Each sentence has at most 10 words.");
        assertThat(resolver.resolve("tweet", null).rules()).hasSize(1);
        assertThat(resolver.resolve("one-liner", null).rules()).hasSize(2);
    }

    @Test
    void summarizesEndToEndWithTheFakeClaude() {
        SummaryResult result = service.summarize(
                SummaryRequest.of("Some text about cats.", resolver.resolve("five-short", null)));

        assertThat(result.compliant()).isTrue();
        assertThat(result.model()).isEqualTo("claude-haiku-5-5");
        // 1,000 input and 100 output tokens at the standard Haiku 5.5 rate.
        assertThat(result.totals().costUsd()).isEqualByComparingTo("0.000150");
    }

    @Test
    void theCliCommandIsWired() {
        assertThat(summarizeCommand).isNotNull();
    }

    @Test
    void jsonWritesSmallCostsAsPlainDecimals() {
        assertThat(json.writeValueAsString(Map.of("costUsd", new BigDecimal("0.0000006"))))
                .isEqualTo("{\"costUsd\":0.0000006}");
    }
}
