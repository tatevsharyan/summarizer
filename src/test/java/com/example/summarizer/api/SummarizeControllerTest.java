package com.example.summarizer.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.example.summarizer.llm.ClaudeClient;
import com.example.summarizer.llm.ClaudeException;
import com.example.summarizer.llm.FakeClaudeClient;

/**
 * The REST API over the real application.yml presets, with a fake Claude and small limits:
 * 2 KB per file, 500 characters of text.
 */
@SpringBootTest(properties = {"summarizer.max-file-size=2KB", "summarizer.max-input-chars=500"})
@AutoConfigureMockMvc
class SummarizeControllerTest {

    private static final String GOOD = "Cats are pets. They hunt mice. They sleep a lot. They purr. People love cats.";
    private static final String FOUR = "Cats are pets. They hunt mice. They sleep a lot. They purr.";
    private static final MediaType PROBLEM = MediaType.APPLICATION_PROBLEM_JSON;

    @TestConfiguration
    static class FakeClaude {
        @Bean
        @Primary
        FakeClaudeClient fakeClaudeClient() {
            return new FakeClaudeClient();
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private FakeClaudeClient claude;

    @BeforeEach
    void freshClaude() {
        claude.reset();
    }

    private ResultActions postJson(String body) throws Exception {
        return mvc.perform(post("/api/summarize").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static MockMultipartFile file(String name, String content) {
        return new MockMultipartFile("file", name, "application/octet-stream",
                content.getBytes(StandardCharsets.UTF_8));
    }

    // --- POST /api/summarize ---

    @Test
    void summarizesTextWithAPreset() throws Exception {
        claude.reply(GOOD);

        postJson("""
                {"text": "An article about cats.", "preset": "five-short"}""")
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.summary").value(GOOD))
                .andExpect(jsonPath("$.compliant").value(true))
                .andExpect(jsonPath("$.violations", hasSize(0)))
                .andExpect(jsonPath("$.bestAttempt").value(1))
                .andExpect(jsonPath("$.model").value("claude-haiku-5-5"))
                .andExpect(jsonPath("$.interruption").value(nullValue()))
                .andExpect(jsonPath("$.attempts", hasSize(1)))
                .andExpect(jsonPath("$.attempts[0].number").value(1))
                .andExpect(jsonPath("$.attempts[0].inputTokens").value(1_000))
                .andExpect(jsonPath("$.attempts[0].outputTokens").value(100))
                .andExpect(jsonPath("$.attempts[0].costUsd").value(0.00015))
                .andExpect(jsonPath("$.totals.inputTokens").value(1_000))
                .andExpect(jsonPath("$.totals.costUsd").value(0.00015));

        assertThat(claude.lastRequest().messages().getFirst().text()).contains("An article about cats.");
    }

    @Test
    void inlineRulesOverrideThePresetAndOverridesReachTheLoop() throws Exception {
        claude.reply("One. Two. Three.");

        postJson("""
                {"text": "Some text.", "preset": "five-short", "rules": {"sentenceCount": {"exact": 3}},
                 "maxAttempts": 1, "model": "claude-sonnet-5-5"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.compliant").value(true))
                .andExpect(jsonPath("$.model").value("claude-sonnet-5-5"));

        assertThat(claude.lastRequest().system()).contains("exactly 3 sentences").contains("at most 10 words");
    }

    @Test
    void aSummaryThatNeverPassesIsStillA200() throws Exception {
        claude.reply(FOUR, FOUR);

        postJson("""
                {"text": "Some text.", "preset": "five-short", "maxAttempts": 2}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.compliant").value(false))
                .andExpect(jsonPath("$.bestAttempt").value(2))
                .andExpect(jsonPath("$.violations[0].rule").value("sentenceCount"))
                .andExpect(jsonPath("$.violations[0].actual").value(4))
                .andExpect(jsonPath("$.violations[0].message")
                        .value("The summary has 4 sentences; expected exactly 5."))
                .andExpect(jsonPath("$.attempts", hasSize(2)));
    }

    @Test
    void aClaudeFailureAfterTheFirstAttemptIsA200WithTheNote() throws Exception {
        claude.reply(FOUR).fail(new ClaudeException("Anthropic is overloaded (529)."));

        postJson("""
                {"text": "Some text.", "preset": "five-short"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value(FOUR))
                .andExpect(jsonPath("$.interruption")
                        .value("Claude stopped responding during attempt 2: Anthropic is overloaded (529)."));
    }

    @Test
    void aClaudeFailureOnTheFirstAttemptIsA502() throws Exception {
        claude.fail(new ClaudeException("Anthropic rejected the credentials (401)."));

        postJson("""
                {"text": "Some text.", "preset": "five-short"}""")
                .andExpect(status().isBadGateway())
                .andExpect(content().contentType(PROBLEM))
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.detail").value("Claude API error: Anthropic rejected the credentials (401)."));
    }

    @Test
    void anUnknownPresetIsA400ListingThePresets() throws Exception {
        postJson("""
                {"text": "Some text.", "preset": "short"}""")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(PROBLEM))
                .andExpect(jsonPath("$.detail")
                        .value("Unknown preset \"short\". Known presets: five-short, one-liner, tweet."));
    }

    @Test
    void noRulesIsA400() throws Exception {
        postJson("""
                {"text": "Some text."}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(startsWith("No rules given.")));
        assertThat(claude.requests()).isEmpty();
    }

    @Test
    void contradictoryLimitsAreA400() throws Exception {
        postJson("""
                {"text": "Some text.", "rules": {"sentenceCount": {"exact": 3, "max": 4}}}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("sentenceCount: use either exact or min/max, not both."));
    }

    @Test
    void anUnknownFieldIsA400NamingIt() throws Exception {
        postJson("""
                {"text": "Some text.", "rules": {"sentenceCounts": {"exact": 3}}}""")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(PROBLEM))
                .andExpect(jsonPath("$.detail")
                        .value("The request body has an unknown field \"rules.sentenceCounts\"."));
    }

    @Test
    void aWrongTypeIsA400NamingTheField() throws Exception {
        postJson("""
                {"text": "Some text.", "preset": "tweet", "maxAttempts": "many"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The request body has an invalid value for \"maxAttempts\"."));
    }

    @Test
    void brokenOrMissingJsonIsA400() throws Exception {
        postJson("{\"text\": ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The request body is not valid JSON."));
        postJson("")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The request body is missing."));
    }

    @Test
    void fewerThanOneAttemptIsA400() throws Exception {
        postJson("""
                {"text": "Some text.", "preset": "tweet", "maxAttempts": 0}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("maxAttempts must be at least 1, was 0."));
    }

    @Test
    void moreAttemptsThanTheLimitIsA400() throws Exception {
        postJson("""
                {"text": "Some text.", "preset": "tweet", "maxAttempts": 11}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .value("At most 10 attempts are allowed (summarizer.max-attempts-limit); 11 were asked for."));
        mvc.perform(multipart("/api/summarize/file").file(file("a.txt", "Text."))
                        .param("preset", "tweet").param("maxAttempts", "11"))
                .andExpect(status().isBadRequest());
        assertThat(claude.requests()).isEmpty();
    }

    @Test
    void missingOrBlankTextIsA400() throws Exception {
        postJson("""
                {"preset": "tweet"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The text has no text to summarize."));
        postJson("""
                {"text": "  ", "preset": "tweet"}""")
                .andExpect(status().isBadRequest());
    }

    @Test
    void textOverTheCharacterLimitIsA413() throws Exception {
        postJson("{\"text\": \"" + "a".repeat(501) + "\", \"preset\": \"tweet\"}")
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.detail")
                        .value("The text has 501 characters; the limit is 500 (summarizer.max-input-chars)."));
    }

    @Test
    void aBodyThatIsNotJsonIsA415() throws Exception {
        mvc.perform(post("/api/summarize").contentType(MediaType.TEXT_PLAIN).content("Some text."))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentType(PROBLEM));
    }

    // --- POST /api/summarize/file ---

    @Test
    void summarizesAnUploadedFile() throws Exception {
        claude.reply("Cats purr.");

        mvc.perform(multipart("/api/summarize/file")
                        .file(file("notes.md", "# Cats\n\nCats purr when they are happy."))
                        .param("preset", "one-liner"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value("Cats purr."))
                .andExpect(jsonPath("$.compliant").value(true));

        assertThat(claude.lastRequest().messages().getFirst().text()).contains("Cats purr when they are happy.");
    }

    @Test
    void fileRulesComeAsAJsonFormFieldAlongWithTheOtherOptions() throws Exception {
        claude.reply("One. Two.");

        mvc.perform(multipart("/api/summarize/file")
                        .file(file("notes.txt", "Some text."))
                        .param("rules", "{\"sentenceCount\": {\"exact\": 2}, \"totalWords\": {\"max\": 5}}")
                        .param("maxAttempts", "1")
                        .param("model", "claude-sonnet-5-5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.compliant").value(true))
                .andExpect(jsonPath("$.model").value("claude-sonnet-5-5"));
    }

    @Test
    void badRulesInAFileRequestAreA400() throws Exception {
        mvc.perform(multipart("/api/summarize/file").file(file("a.txt", "Text.")).param("rules", "{sentenceCount"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The rules field is not valid JSON."));
        mvc.perform(multipart("/api/summarize/file").file(file("a.txt", "Text."))
                        .param("rules", "{\"sentences\": {\"exact\": 2}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("The rules field has an unknown field \"sentences\"."));
    }

    @Test
    void aMissingFileIsA400() throws Exception {
        mvc.perform(multipart("/api/summarize/file").param("preset", "tweet"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(PROBLEM))
                .andExpect(jsonPath("$.detail").value(containsString("file")));
    }

    @Test
    void anUnsupportedFileTypeIsA415() throws Exception {
        mvc.perform(multipart("/api/summarize/file").file(file("data.csv", "a,b")).param("preset", "tweet"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.detail")
                        .value("Cannot read \"data.csv\": supported files are .txt, .md, .pdf and .docx."));
    }

    @Test
    void anUnreadableFileIsA422() throws Exception {
        MockMultipartFile latin1 = new MockMultipartFile("file", "old.txt", "text/plain",
                "café".getBytes(StandardCharsets.ISO_8859_1));

        mvc.perform(multipart("/api/summarize/file").file(latin1).param("preset", "tweet"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("\"old.txt\" is not UTF-8 text."));
    }

    @Test
    void aFileOverTheSizeLimitIsA413() throws Exception {
        mvc.perform(multipart("/api/summarize/file").file(file("big.txt", "x".repeat(2_049)))
                        .param("preset", "tweet"))
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.detail")
                        .value("\"big.txt\" is 2049 bytes; the limit is 2048 bytes (summarizer.max-file-size)."));
        assertThat(claude.requests()).isEmpty();
    }

    // --- GET /api/presets ---

    @Test
    void listsThePresetsWithTheirRulesAndDescriptions() throws Exception {
        mvc.perform(get("/api/presets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].name").value("five-short"))
                .andExpect(jsonPath("$[0].rules.sentenceCount.exact").value(5))
                .andExpect(jsonPath("$[0].rules.wordsPerSentence.max").value(10))
                // Only the limits a preset sets are listed.
                .andExpect(jsonPath("$[0].rules.wordsPerSentence.min").doesNotExist())
                .andExpect(jsonPath("$[0].rules.totalWords").doesNotExist())
                .andExpect(jsonPath("$[0].rules.empty").doesNotExist())
                .andExpect(jsonPath("$[0].description[0]").value("The summary has exactly 5 sentences."))
                .andExpect(jsonPath("$[2].name").value("tweet"));
    }

    @Test
    void anUnknownPathIsA404Problem() throws Exception {
        mvc.perform(get("/api/nothing"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType(PROBLEM));
    }
}
