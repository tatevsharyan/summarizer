package com.example.summarizer.extract;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Component;

import com.example.summarizer.config.SummarizerProperties;
import com.example.summarizer.extract.InputException.Kind;

/**
 * Turns the input into the text to summarize, and enforces the size limits:
 * {@code summarizer.max-file-size} before a file is parsed, and
 * {@code summarizer.max-input-chars} on the resulting text.
 */
@Component
public class TextExtractor {

    /** File types by extension. */
    enum FileType { TEXT, PDF, DOCX }

    private static final char BOM = '﻿';

    private final long maxFileBytes;
    private final int maxInputChars;

    public TextExtractor(SummarizerProperties properties) {
        this.maxFileBytes = properties.maxFileSize().toBytes();
        this.maxInputChars = properties.maxInputChars();
    }

    /** Text given directly (stdin or a request body). */
    public String fromText(String text) {
        return checked(text == null ? "" : stripBom(text), "The text");
    }

    /**
     * A file, typed by its extension: {@code .txt}, {@code .md}/{@code .markdown},
     * {@code .pdf} or {@code .docx}.
     *
     * @param fileName used for the type and in messages; a path is fine
     */
    public String fromFile(String fileName, byte[] content) {
        String name = fileName == null ? "" : fileName;
        FileType type = typeOf(name);
        if (content.length > maxFileBytes) {
            throw new InputException(Kind.TOO_LARGE, "\"" + name + "\" is " + content.length
                    + " bytes; the limit is " + maxFileBytes + " bytes (summarizer.max-file-size).");
        }
        String text = switch (type) {
            case TEXT -> utf8(name, content);
            case PDF -> pdf(name, content);
            case DOCX -> docx(name, content);
        };
        return checked(text, "\"" + name + "\"");
    }

    static FileType typeOf(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".markdown")) {
            return FileType.TEXT;
        }
        if (lower.endsWith(".pdf")) {
            return FileType.PDF;
        }
        if (lower.endsWith(".docx")) {
            return FileType.DOCX;
        }
        throw new InputException(Kind.UNSUPPORTED_TYPE, "Cannot read \"" + fileName
                + "\": supported files are .txt, .md, .pdf and .docx.");
    }

    private String checked(String text, String what) {
        String stripped = text.strip();
        if (stripped.isEmpty()) {
            throw new InputException(Kind.EMPTY, what + " has no text to summarize.");
        }
        int chars = stripped.codePointCount(0, stripped.length());
        if (chars > maxInputChars) {
            throw new InputException(Kind.TOO_LARGE, what + " has " + chars
                    + " characters; the limit is " + maxInputChars + " (summarizer.max-input-chars).");
        }
        return stripped;
    }

    private static String utf8(String name, byte[] content) {
        try {
            String text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content))
                    .toString();
            return stripBom(text);
        } catch (CharacterCodingException e) {
            throw new InputException(Kind.UNREADABLE, "\"" + name + "\" is not UTF-8 text.", e);
        }
    }

    private static String pdf(String name, byte[] content) {
        try (PDDocument document = Loader.loadPDF(content)) {
            String text = new PDFTextStripper().getText(document);
            if (text.isBlank()) {
                throw new InputException(Kind.UNREADABLE, "\"" + name
                        + "\" has no text layer (is it a scan?). Only PDFs with selectable text can be read.");
            }
            return text;
        } catch (InvalidPasswordException e) {
            throw new InputException(Kind.UNREADABLE, "\"" + name + "\" is password-protected.", e);
        } catch (IOException e) {
            throw new InputException(Kind.UNREADABLE, "\"" + name + "\" is not a readable PDF.", e);
        }
    }

    private static String docx(String name, byte[] content) {
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(content));
             XWPFWordExtractor extractor = new XWPFWordExtractor(document)) {
            return extractor.getText();
        } catch (IOException | RuntimeException e) {
            // POI signals a non-DOCX or broken ZIP with assorted runtime exceptions.
            throw new InputException(Kind.UNREADABLE, "\"" + name + "\" is not a readable DOCX file.", e);
        }
    }

    private static String stripBom(String text) {
        return !text.isEmpty() && text.charAt(0) == BOM ? text.substring(1) : text;
    }
}
