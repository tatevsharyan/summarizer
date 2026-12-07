package com.example.summarizer.extract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

import com.example.summarizer.config.Effort;
import com.example.summarizer.config.SummarizerProperties;
import com.example.summarizer.config.SummarizerProperties.Pricing;
import com.example.summarizer.config.SummarizerProperties.Rate;
import com.example.summarizer.extract.InputException.Kind;

class TextExtractorTest {

    private static TextExtractor extractor(int maxInputChars, DataSize maxFileSize) {
        Rate rate = new Rate(BigDecimal.ONE, BigDecimal.ONE);
        return new TextExtractor(new SummarizerProperties("claude-haiku-5-5", Effort.MEDIUM, 5, 10,
                maxInputChars, maxFileSize, new Pricing(100_000, rate, rate), Map.of()));
    }

    private final TextExtractor extractor = extractor(1_000, DataSize.ofMegabytes(1));

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    // --- fixtures built in code, so the repo holds no binary files ---

    private static byte[] pdf(String... lines) throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            if (lines.length > 0) {
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.newLineAtOffset(72, 700);
                    for (String line : lines) {
                        content.showText(line);
                        content.newLineAtOffset(0, -16);
                    }
                    content.endText();
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }

    private static byte[] encryptedPdf() throws IOException {
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            document.protect(new StandardProtectionPolicy("owner-secret", "user-secret", new AccessPermission()));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        }
    }

    private static byte[] docx(String... paragraphs) throws IOException {
        try (XWPFDocument document = new XWPFDocument()) {
            for (String paragraph : paragraphs) {
                document.createParagraph().createRun().setText(paragraph);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.write(out);
            return out.toByteArray();
        }
    }

    // --- plain text ---

    @Test
    void plainTextIsTrimmedAndKeepsItsLineBreaks() {
        assertThat(extractor.fromText("\n  First line.\nSecond line.  \n")).isEqualTo("First line.\nSecond line.");
    }

    @Test
    void plainTextLosesALeadingByteOrderMark() {
        assertThat(extractor.fromText("﻿Hello.")).isEqualTo("Hello.");
    }

    @Test
    void blankTextIsRejected() {
        assertThatThrownBy(() -> extractor.fromText(" \n "))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.EMPTY))
                .hasMessage("The text has no text to summarize.");
        assertThatThrownBy(() -> extractor.fromText(null)).isInstanceOf(InputException.class);
    }

    // --- standard input ---

    @Test
    void standardInputIsReadAsUtf8() {
        assertThat(extractor.fromStdin(new ByteArrayInputStream(utf8("\uFEFF  Բարև, cats.\n"))))
                .isEqualTo("Բարև, cats.");
    }

    @Test
    void standardInputMustBeUtf8() {
        byte[] latin1 = "café".getBytes(StandardCharsets.ISO_8859_1);

        assertThatThrownBy(() -> extractor.fromStdin(new ByteArrayInputStream(latin1)))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.UNREADABLE))
                .hasMessage("Standard input is not UTF-8 text.");
    }

    @Test
    void standardInputOverTheFileSizeLimitIsCutOff() {
        TextExtractor tiny = extractor(1_000, DataSize.ofBytes(10));

        assertThat(tiny.fromStdin(new ByteArrayInputStream(utf8("0123456789")))).isEqualTo("0123456789");
        assertThatThrownBy(() -> tiny.fromStdin(new ByteArrayInputStream(utf8("0123456789X"))))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.TOO_LARGE))
                .hasMessage("Standard input is over the limit of 10 bytes (summarizer.max-file-size).");
    }

    @Test
    void blankStandardInputIsRejected() {
        assertThatThrownBy(() -> extractor.fromStdin(new ByteArrayInputStream(new byte[0])))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.EMPTY))
                .hasMessage("Standard input has no text to summarize.");
    }

    @Test
    void theFileSizeCanBeCheckedBeforeReading() {
        TextExtractor tiny = extractor(1_000, DataSize.ofBytes(10));

        tiny.checkFileSize("ok.pdf", 10);
        assertThatThrownBy(() -> tiny.checkFileSize("big.pdf", 11))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.TOO_LARGE))
                .hasMessage("\"big.pdf\" is 11 bytes; the limit is 10 bytes (summarizer.max-file-size).");
    }

    @Test
    void textOverTheCharacterLimitIsRejected() {
        TextExtractor small = extractor(10, DataSize.ofMegabytes(1));

        assertThat(small.fromText("0123456789")).hasSize(10);
        assertThatThrownBy(() -> small.fromText("0123456789X"))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.TOO_LARGE))
                .hasMessage("The text has 11 characters; the limit is 10 (summarizer.max-input-chars).");
    }

    @Test
    void theLimitCountsCharactersNotBytes() {
        // 10 Armenian letters are 20 bytes in UTF-8 but 10 characters.
        assertThat(extractor(10, DataSize.ofMegabytes(1)).fromText("Բարևաշխարհ")).hasSize(10);
    }

    // --- .txt and .md ---

    @Test
    void readsTxtAndMarkdownAsUtf8() {
        assertThat(extractor.fromFile("notes.txt", utf8("Plain notes. Ünïcödé."))).isEqualTo("Plain notes. Ünïcödé.");
        assertThat(extractor.fromFile("README.md", utf8("# Title\n\nSome *markdown*.")))
                .isEqualTo("# Title\n\nSome *markdown*.");
        assertThat(extractor.fromFile("doc.MARKDOWN", utf8("Upper-case extension."))).isNotBlank();
    }

    @Test
    void txtWithAByteOrderMark() {
        byte[] withBom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, 'H', 'i', '.'};
        assertThat(extractor.fromFile("bom.txt", withBom)).isEqualTo("Hi.");
    }

    @Test
    void txtThatIsNotUtf8IsUnreadable() {
        byte[] latin1 = "café".getBytes(StandardCharsets.ISO_8859_1);

        assertThatThrownBy(() -> extractor.fromFile("old.txt", latin1))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.UNREADABLE))
                .hasMessage("\"old.txt\" is not UTF-8 text.");
    }

    @Test
    void emptyFileHasNoText() {
        assertThatThrownBy(() -> extractor.fromFile("empty.md", new byte[0]))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.EMPTY))
                .hasMessage("\"empty.md\" has no text to summarize.");
    }

    // --- PDF ---

    @Test
    void readsTheTextOfAPdf() throws IOException {
        String text = extractor.fromFile("report.pdf", pdf("Quarterly report.", "Sales grew by 12 percent."));

        assertThat(text).contains("Quarterly report.").contains("Sales grew by 12 percent.");
    }

    @Test
    void aPdfWithoutTextIsLikelyAScan() throws IOException {
        assertThatThrownBy(() -> extractor.fromFile("scan.pdf", pdf()))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.UNREADABLE))
                .hasMessageContaining("has no text layer");
    }

    @Test
    void aPasswordProtectedPdf() throws IOException {
        assertThatThrownBy(() -> extractor.fromFile("secret.pdf", encryptedPdf()))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.UNREADABLE))
                .hasMessage("\"secret.pdf\" is password-protected.");
    }

    @Test
    void aBrokenPdf() {
        assertThatThrownBy(() -> extractor.fromFile("broken.pdf", utf8("this is not a pdf")))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.UNREADABLE))
                .hasMessage("\"broken.pdf\" is not a readable PDF.");
    }

    // --- DOCX ---

    @Test
    void readsTheParagraphsOfADocx() throws IOException {
        String text = extractor.fromFile("memo.docx", docx("Memo to the team.", "The launch moves to May."));

        assertThat(text).isEqualTo("Memo to the team.\nThe launch moves to May.");
    }

    @Test
    void aBrokenDocx() {
        assertThatThrownBy(() -> extractor.fromFile("broken.docx", utf8("not a zip")))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.UNREADABLE))
                .hasMessage("\"broken.docx\" is not a readable DOCX file.");
    }

    @Test
    void aPdfRenamedToDocxIsUnreadable() throws IOException {
        assertThatThrownBy(() -> extractor.fromFile("wrong.docx", pdf("Hello.")))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.UNREADABLE));
    }

    // --- types and file size ---

    @Test
    void unsupportedTypes() {
        for (String name : new String[] {"old.doc", "sheet.xlsx", "image.png", "no-extension"}) {
            assertThatThrownBy(() -> extractor.fromFile(name, utf8("x")))
                    .isInstanceOfSatisfying(InputException.class,
                            e -> assertThat(e.kind()).isEqualTo(Kind.UNSUPPORTED_TYPE))
                    .hasMessage("Cannot read \"" + name + "\": supported files are .txt, .md, .pdf and .docx.");
        }
    }

    @Test
    void aFileOverTheSizeLimitIsRejectedBeforeItIsParsed() {
        TextExtractor tiny = extractor(1_000, DataSize.ofBytes(10));

        assertThatThrownBy(() -> tiny.fromFile("big.pdf", new byte[11]))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.TOO_LARGE))
                .hasMessage("\"big.pdf\" is 11 bytes; the limit is 10 bytes (summarizer.max-file-size).");
    }

    @Test
    void theCharacterLimitAppliesToTheExtractedText() throws IOException {
        TextExtractor small = extractor(10, DataSize.ofMegabytes(1));

        assertThatThrownBy(() -> small.fromFile("memo.docx", docx("This paragraph is longer than ten characters.")))
                .isInstanceOfSatisfying(InputException.class, e -> assertThat(e.kind()).isEqualTo(Kind.TOO_LARGE))
                .hasMessageStartingWith("\"memo.docx\" has 45 characters; the limit is 10");
    }

    @Test
    void httpStatusPerKind() {
        assertThat(Kind.EMPTY.httpStatus()).isEqualTo(400);
        assertThat(Kind.TOO_LARGE.httpStatus()).isEqualTo(413);
        assertThat(Kind.UNSUPPORTED_TYPE.httpStatus()).isEqualTo(415);
        assertThat(Kind.UNREADABLE.httpStatus()).isEqualTo(422);
    }
}
