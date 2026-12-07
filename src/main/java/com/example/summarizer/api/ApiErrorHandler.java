package com.example.summarizer.api;

import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.example.summarizer.config.SummarizerProperties;
import com.example.summarizer.extract.InputException;
import com.example.summarizer.llm.ClaudeException;
import com.example.summarizer.pattern.InvalidPatternException;

import tools.jackson.core.JacksonException;
import tools.jackson.core.exc.StreamReadException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

/**
 * Turns failures into RFC 9457 problem details ({@code application/problem+json}) whose
 * {@code detail} is a plain sentence: 400 bad rules, unknown preset or bad request; 413 too
 * large; 415/422 unsupported or unreadable file; 502 Claude failing on the first attempt.
 * Spring's own errors (missing part, wrong method, 404) come out in the same shape.
 */
@RestControllerAdvice
public class ApiErrorHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiErrorHandler.class);

    private final long maxFileBytes;

    public ApiErrorHandler(SummarizerProperties properties) {
        this.maxFileBytes = properties.maxFileSize().toBytes();
    }

    @ExceptionHandler(InvalidPatternException.class)
    ProblemDetail invalidPattern(InvalidPatternException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(InputException.class)
    ProblemDetail badInput(InputException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(e.kind().httpStatus()), e.getMessage());
    }

    @ExceptionHandler(ClaudeException.class)
    ProblemDetail claudeFailed(ClaudeException e) {
        log.warn("Claude failed on the first attempt: {}", e.getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, "Claude API error: " + e.getMessage());
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String detail = e.getCause() instanceof JacksonException jackson
                ? describe(jackson, "The request body")
                : "The request body is missing.";
        return problem(e, headers, HttpStatus.BAD_REQUEST, detail, request);
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        // The servlet container refused the upload before the controller ran.
        return problem(e, headers, HttpStatus.CONTENT_TOO_LARGE, "The file is over the limit of "
                + maxFileBytes + " bytes (summarizer.max-file-size).", request);
    }

    private ResponseEntity<Object> problem(Exception e, HttpHeaders headers, HttpStatus status,
                                           String detail, WebRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
        return handleExceptionInternal(e, body, headers, status, request);
    }

    /**
     * One sentence about bad JSON, naming the field when Jackson knows it.
     *
     * @param what the JSON's source for messages, e.g. "The request body"
     */
    static String describe(JacksonException e, String what) {
        String field = e.getPath().stream()
                .map(ref -> ref.getPropertyName() != null ? ref.getPropertyName() : "[" + ref.getIndex() + "]")
                .collect(Collectors.joining(".")).replace(".[", "[");
        if (e instanceof UnrecognizedPropertyException) {
            return what + " has an unknown field \"" + field + "\".";
        }
        if (e instanceof StreamReadException || field.isEmpty()) {
            return what + " is not valid JSON.";
        }
        return what + " has an invalid value for \"" + field + "\".";
    }
}
