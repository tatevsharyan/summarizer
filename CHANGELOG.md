# Changelog

## v0.1.0: first release (2026-12-08)

LLMs are good at summarizing but unreliable at exact form constraints such as "5 sentences,
at most 10 words each". This release keeps the model honest: Java owns the loop, checks every
reply deterministically, and sends Claude precise feedback until the summary fits.

### How it works

- A **pattern** combines rules (sentence count, words per sentence, total words, total
  characters), as named presets from `application.yml`, inline rules, or both. Inline rules
  replace the preset's rule of the same kind.
- The system prompt is generated from the rules. Claude's reply is checked exactly as written.
- A rejected summary stays in the conversation, followed by a `REJECTED` turn listing every
  problem, naming the sentence when there is one
  (`Sentence 3 has 13 words; max is 10: "…"`).
- The loop stops at the first compliant summary, or after N attempts (default 5, capped at 10
  by `summarizer.max-attempts-limit`), returning the attempt with the fewest problems.
- Each attempt records input and output tokens, cost (priced per attempt by prompt size) and
  duration. If Claude fails after the first attempt, the best attempt so far is returned with
  an `interruption` note.

A real run: the ~300-word Olist dataset description, asked for 2 sentences and at most
15 words, passed on attempt 4. It used 4,932 tokens and cost $0.0010 on Claude Haiku 5.5.

### Interfaces

- **CLI**: `summarize [FILE | -]` with `--preset`, inline rule flags, `--max-attempts`,
  `--model` and `--json`. The summary goes to stdout; progress, status and problems go to
  stderr. Exit codes: 0 compliant, 1 bad input, 2 not compliant, 3 Claude error.
- **REST** (`serve`): `POST /api/summarize` (JSON), `POST /api/summarize/file` (multipart),
  `GET /api/presets`. Errors are RFC 9457 problem details (400 / 413 / 415 / 422 / 502).
  Unknown JSON fields are rejected by name. Binds to 127.0.0.1 by default.
- **Docker**: multi-stage build, non-root JRE image, files mounted at `/data`.

### Input

Plain text and stdin, `.txt`/`.md` (strict UTF-8), PDF (PDFBox 3.0.8) and DOCX (Apache POI
6.0.0). File size (20 MB) is checked before reading, characters (400,000) after.

### Stack

Java 21, Spring Boot 4.1, the official Anthropic Java SDK 3.17.0 (Claude Haiku 5.5 by default,
`medium` effort), Jackson 3, JUnit 5. 186 tests, run against a scripted fake Claude, a local
fake of the Messages API and a real Tomcat for upload limits. The tests make no API calls.

### Credentials

`ant auth login`, `ANTHROPIC_API_KEY`, or `ANTHROPIC_AUTH_TOKEN` for a bearer token. A 401
says which of these was rejected, or that none is set.

### Known limitations

- The counting rules are simple on purpose: "Dr." ends a sentence. Claude is told the same rules.
- Java checks form only; whether a summary is meaningful depends on the prompt and the model.
- No OCR: a scanned PDF without a text layer is rejected (422).
- The REST API has no login and is meant for local use.
- Cost figures use the configured prices (Haiku 5.5). Update `summarizer.pricing` when
  switching models.
