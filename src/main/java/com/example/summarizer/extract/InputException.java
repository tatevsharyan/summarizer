package com.example.summarizer.extract;

/**
 * Input that cannot be summarized. CLI exit code 1; the HTTP status depends on the kind.
 */
public class InputException extends RuntimeException {

    public enum Kind {
        /** No text, or a bad request: HTTP 400. */
        EMPTY(400),
        /** Over the character or file size limit: HTTP 413. */
        TOO_LARGE(413),
        /** A file type the summarizer does not read: HTTP 415. */
        UNSUPPORTED_TYPE(415),
        /** A supported type that could not be read: HTTP 422. */
        UNREADABLE(422);

        private final int httpStatus;

        Kind(int httpStatus) {
            this.httpStatus = httpStatus;
        }

        public int httpStatus() {
            return httpStatus;
        }
    }

    private final Kind kind;

    public InputException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public InputException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
