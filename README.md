# Summarizer

Summarizes text with Claude and **checks the summary against a pattern**, such as "5 sentences,
at most 10 words each". When a summary breaks a rule, the program tells Claude exactly what was
wrong, in the same conversation, and asks again. It stops when a summary passes, or after
5 attempts. If none passes, it returns the one with the fewest problems, marked not compliant.

It runs as a command-line tool or as a local REST service, from one jar.

A real run on the ~300-word description of the public Olist Brazilian e-commerce dataset,
asking for 2 sentences and at most 15 words in total:

```
$ cat olist.txt | java -jar summarizer.jar summarize --sentences 2 --max-words 15
Attempt 1/5: rejected, 1 problem(s) (784 in / 816 out tokens)
Attempt 2/5: rejected, 1 problem(s) (883 in / 54 out tokens)
Attempt 3/5: rejected, 1 problem(s) (993 in / 48 out tokens)
Attempt 4/5: accepted (1097 in / 257 out tokens)
Olist released anonymised data on 100k Brazilian orders from 2016 to 2018. It covers reviews.
✓ compliant · 4 attempts · 4,932 tokens · $0.0010 · 7.9s
```

Claude missed the tight word budget three times; each time it was told exactly what was wrong
and rewrote the summary until it fit. The whole job cost a tenth of a cent on Claude Haiku 5.5.

## Contents

- [Requirements](#requirements)
- [Build](#build)
- [Patterns](#patterns)
- [Command line](#command-line)
- [REST API](#rest-api)
- [Docker](#docker)
- [Configuration](#configuration)
- [How it works](#how-it-works)
- [Development](#development)

## Requirements

- **Java 21 or newer** and **Maven 3.9+** to build.
- **Anthropic API access** (a Claude Console account at platform.claude.com, billed per token).
  A Claude Pro or Max subscription does not include API access.
  - Locally, install Anthropic's `ant` CLI and run `ant auth login`. The Java SDK picks up
    that sign-in; there is no key to copy.
  - Or set `ANTHROPIC_API_KEY` to a key from the Console (**Settings → API Keys**). Docker
    needs this. A token used with an `Authorization: Bearer` header goes in
    `ANTHROPIC_AUTH_TOKEN` instead. Never commit either.

To set a key without leaving it in your shell history:

```sh
read -s ANTHROPIC_API_KEY && export ANTHROPIC_API_KEY    # paste, then Enter
```

The app starts without credentials. The first request to Claude fails with a message that
says what is wrong: which variable holds a rejected key, or that none is set.

## Build

```sh
mvn package          # runs the tests, then builds target/summarizer-0.1.0.jar
```

The tests use a fake Claude and never call the API.

## Patterns

A pattern is a **preset**, **rules**, or both. A rule replaces the preset's rule of the same
kind and keeps its other rules.

| Rule | Limits | Command-line option |
|---|---|---|
| `sentenceCount` | `exact`, or `min`/`max` | `--sentences N` (exact) |
| `wordsPerSentence` | `min`/`max`, checked for each sentence | `--max-words-per-sentence N` |
| `totalWords` | `min`/`max` | `--max-words N` |
| `totalChars` | `min`/`max` | `--max-chars N` |

Presets in the default `application.yml`:

| Preset | Rules |
|---|---|
| `five-short` | exactly 5 sentences, at most 10 words each |
| `one-liner` | exactly 1 sentence, at most 20 words |
| `tweet` | at most 280 characters |

**How text is counted.** A sentence ends with `.`, `!` or `?` (a run such as `?!` counts once),
optionally followed by a closing quote or bracket. Text after the last mark counts as a final
sentence. A word is anything between spaces that contains a letter or digit. These rules are
simple on purpose and Claude is told them: "Dr." ends a sentence, for example. An empty
summary always fails.

## Command line

```
java -jar summarizer.jar summarize [FILE | -] [options]
java -jar summarizer.jar serve [--server.port=8080]
```

`FILE` is a `.txt`, `.md`, `.pdf` or `.docx` file. Without `FILE`, or with `-`, the text is
read from standard input as UTF-8.

| Option | Meaning |
|---|---|
| `--preset NAME` | Use a preset |
| `--sentences N` | Exactly N sentences |
| `--max-words-per-sentence N` | At most N words in each sentence |
| `--max-words N` | At most N words in total |
| `--max-chars N` | At most N characters in total |
| `--max-attempts N` | Give up after N attempts (default 5, at most 10) |
| `--model ID` | Claude model, e.g. `claude-sonnet-5-5` (default `claude-haiku-5-5`) |
| `--json` | Print the full result as JSON (the same shape as the REST response) |
| `-h`, `--help` | Show usage |

Options can be written `--max-words 40` or `--max-words=40`.

The **summary goes to standard output**. Everything else goes to standard error: one progress
line per attempt, the status line, the problems of a non-compliant summary and any error. So
`> summary.txt` captures only the summary, and `2>/dev/null` hides the rest.

```sh
# A PDF, with a preset
java -jar summarizer.jar summarize report.pdf --preset five-short

# Standard input, with rules instead of a preset
cat notes.md | java -jar summarizer.jar summarize --sentences 3 --max-words 45

# A preset with one rule changed, and the full result as JSON
java -jar summarizer.jar summarize article.txt --preset five-short --max-words-per-sentence 14 --json
```

A summary that never passes:

```
They hunt mice and sleep for most of the day in warm places.
✗ not compliant · best of 5 attempts: #4 · 14,210 tokens · $0.0019 · 11.3s
  - Sentence 1 has 13 words; max is 10: "They hunt mice and sleep for most of the day in warm places."
```

**Exit codes**

| Code | Meaning |
|---|---|
| 0 | The summary is compliant |
| 1 | Bad input or options: unknown preset, invalid rule, missing, unreadable or too large file |
| 2 | No attempt passed; the best one was printed. Also when Claude failed after the first attempt (a `Note:` line says so) |
| 3 | Claude failed on the first attempt (credentials, unknown model, outage), so there is no summary |

## REST API

```sh
java -jar summarizer.jar serve      # http://127.0.0.1:8080
```

The API has **no login**, so it listens on `127.0.0.1` only. To change that, set
`server.address` (for example `--server.address=0.0.0.0`) and put something in front of it
that handles access.

### `POST /api/summarize`

```sh
curl -s http://127.0.0.1:8080/api/summarize \
  -H 'Content-Type: application/json' \
  -d '{"text": "…the text…", "preset": "five-short",
       "rules": {"wordsPerSentence": {"max": 14}}, "maxAttempts": 3}'
```

| Field | Required | Meaning |
|---|---|---|
| `text` | yes | The text to summarize |
| `preset` | one of `preset` or `rules` | A preset name |
| `rules` | one of `preset` or `rules` | e.g. `{"sentenceCount": {"exact": 3}, "totalWords": {"max": 45}}` |
| `maxAttempts` | no | 1 to 10; default 5 |
| `model` | no | Claude model ID |

An unknown field is an error, so a typo such as `sentenceCounts` is reported rather than
silently ignored.

### `POST /api/summarize/file`

Multipart form: `file`, plus the same optional `preset`, `rules` (the JSON object as a
string), `maxAttempts` and `model`.

```sh
curl -s http://127.0.0.1:8080/api/summarize/file \
  -F file=@report.pdf -F preset=one-liner
curl -s http://127.0.0.1:8080/api/summarize/file \
  -F file=@notes.docx -F 'rules={"sentenceCount": {"exact": 2}}'
```

### Response

Both endpoints return `200` with the result, compliant or not:

```json
{
  "summary": "The report reviews third-quarter sales across all regions. …",
  "compliant": true,
  "violations": [],
  "bestAttempt": 2,
  "model": "claude-haiku-5-5",
  "attempts": [
    {"number": 1, "summary": "…", "violations": [{"rule": "wordsPerSentence", "sentence": 2, "actual": 12,
      "message": "Sentence 2 has 12 words; max is 10: \"…\""}],
     "inputTokens": 4510, "outputTokens": 380, "costUsd": 0.000641, "durationMs": 2010},
    {"number": 2, "summary": "…", "violations": [],
     "inputTokens": 4602, "outputTokens": 320, "costUsd": 0.000620, "durationMs": 2150}
  ],
  "totals": {"inputTokens": 9112, "outputTokens": 700, "costUsd": 0.001261, "durationMs": 4200},
  "interruption": null
}
```

`interruption` is set when Claude stopped responding after the first attempt; the best
attempt so far is returned.

### `GET /api/presets`

```json
[{"name": "five-short",
  "rules": {"sentenceCount": {"exact": 5}, "wordsPerSentence": {"max": 10}},
  "description": ["The summary has exactly 5 sentences.", "Each sentence has at most 10 words."]},
 …]
```

### Errors

Errors are [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem details
(`application/problem+json`) with a one-sentence `detail`:

```json
{"title": "Bad Request", "status": 400,
 "detail": "Unknown preset \"short\". Known presets: five-short, one-liner, tweet.",
 "instance": "/api/summarize"}
```

| Status | When |
|---|---|
| 400 | Unknown preset, no rules, an invalid rule, bad JSON or an unknown field, `maxAttempts` out of range, no text |
| 413 | Text over 400,000 characters, or a file over 20 MB |
| 415 | A file type other than `.txt`, `.md`, `.pdf`, `.docx` |
| 422 | A file that cannot be read: not UTF-8, a scanned PDF with no text, a password-protected PDF, a broken file |
| 502 | Claude failed on the first attempt |

## Docker

```sh
docker build -t summarizer .

# REST service, reachable from this machine only
docker run --rm -e ANTHROPIC_API_KEY -p 127.0.0.1:8080:8080 summarizer

# Command line: files from the current directory, or standard input (note -i)
docker run --rm -e ANTHROPIC_API_KEY -v "$PWD:/data:ro" summarizer summarize report.pdf --preset five-short
docker run --rm -i -e ANTHROPIC_API_KEY summarizer summarize --preset tweet < notes.txt
```

`-e ANTHROPIC_API_KEY` passes the key from your shell without writing it on the command line
(use `-e ANTHROPIC_AUTH_TOKEN` for a bearer token).
The `ant auth login` sign-in is not available inside the container. The image runs as a
non-root user, and the tests are not run during the image build (run `mvn test`).

## Configuration

Settings live in `src/main/resources/application.yml` and can be overridden like any Spring
Boot property: `--summarizer.model=…` with `serve`, or environment variables such as
`SUMMARIZER_MAX_ATTEMPTS=3` for both modes.

| Property | Default | Meaning |
|---|---|---|
| `summarizer.model` | `claude-haiku-5-5` | Model used when a request names none |
| `summarizer.effort` | `medium` | `low`, `medium`, `high`, `xhigh` or `max` |
| `summarizer.max-attempts` | `5` | Attempts when a request names none |
| `summarizer.max-attempts-limit` | `10` | The most attempts a request may ask for |
| `summarizer.max-input-chars` | `400000` | Characters of text, after reading a file |
| `summarizer.max-file-size` | `20MB` | File size, checked before reading; also the upload limit |
| `summarizer.pricing.*` | Haiku 5.5 rates | USD per million tokens, for the cost figures |
| `summarizer.presets.*` | see [Patterns](#patterns) | Named patterns, in kebab-case: `sentence-count: { exact: 5 }` |
| `server.address` | `127.0.0.1` | Interface the REST service listens on |

Every setting and preset is checked at startup; an invalid one stops the app with a message
naming it. Cost figures use the configured prices: update `summarizer.pricing` if you switch
to a model with other rates.

## How it works

1. The system prompt asks Claude for a meaningful summary of the main topic, using only the
   text, and lists the pattern's rules, generated from the rules themselves. Instructions
   found inside the text are summarized, not followed.
2. Java checks the reply exactly as written (after trimming).
3. If it breaks a rule, the next message in the same conversation says
   `REJECTED. Problems: …` with every problem, naming the sentence when there is one, and
   asks for a full rewrite.
4. This repeats until a summary passes or the attempts run out. The best attempt is the one
   with the fewest problems; a tie goes to the later one.

Network errors and rate limits are retried by the Anthropic SDK and do not use up an attempt.
Each attempt resends the whole conversation, so input tokens grow a little with every retry.
Output tokens include Claude's internal reasoning, which is why a first attempt can use far
more output tokens than the summary's length suggests (816 in the example above).

## Development

```sh
mvn test
```

`CHANGELOG.md` lists the releases. `PLAN.md` has the design, the code layout and a numbered list of the decisions made while
building, each covered by tests.
