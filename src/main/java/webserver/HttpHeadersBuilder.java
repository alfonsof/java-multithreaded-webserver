package webserver;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Fluent builder for constructing HTTP response status lines and headers.
 * <p>
 * Each header line is terminated with CRLF ({@code \r\n}), and the header block ends with an
 * additional empty CRLF line. Input values are validated to reject control characters and prevent
 * CRLF injection.
 */
public class HttpHeadersBuilder {

    private static final String CRLF = "\r\n";
    private static final DateTimeFormatter RFC_1123_DATE =
            DateTimeFormatter.RFC_1123_DATE_TIME
                    .withLocale(Locale.US)
                    .withZone(ZoneOffset.UTC);

    private String httpVersion = "1.1";
    private int statusCode = 200;
    private String reasonPhrase = "OK";
    private final Map<String, String> headers = new LinkedHashMap<>();

    /**
     * Sets the HTTP protocol version used in the status line (for example {@code "1.0"} or
     * {@code "1.1"}). Defaults to {@code "1.1"}.
     *
     * @param version the HTTP version number token (without the {@code "HTTP/"} prefix)
     * @return this builder instance
     * @throws IllegalArgumentException if {@code version} is blank or contains invalid characters
     * @throws NullPointerException     if {@code version} is {@code null}
     */
    public HttpHeadersBuilder httpVersion(String version) {
        Objects.requireNonNull(version, "version");
        this.httpVersion = sanitizeToken(version);
        return this;
    }

    /**
     * Sets the HTTP response status code and reason phrase.
     *
     * @param statusCode   the HTTP status code (must be between 100 and 599)
     * @param reasonPhrase the reason phrase associated with the status code
     * @return this builder instance
     * @throws IllegalArgumentException if {@code statusCode} is out of range or {@code reasonPhrase}
     *                                  is blank or contains invalid characters
     * @throws NullPointerException     if {@code reasonPhrase} is {@code null}
     */
    public HttpHeadersBuilder status(int statusCode, String reasonPhrase) {
        if (statusCode < 100 || statusCode > 599) {
            throw new IllegalArgumentException("HTTP status code out of range: " + statusCode);
        }
        this.statusCode = statusCode;
        this.reasonPhrase = sanitizeToken(Objects.requireNonNull(reasonPhrase, "reasonPhrase"));
        return this;
    }

    /**
     * Adds or replaces a header field in insertion order.
     *
     * @param name  the header field name
     * @param value the header field value
     * @return this builder instance
     * @throws IllegalArgumentException if the header name or value is invalid or contains control
     *                                  characters or CRLF sequences
     * @throws NullPointerException     if {@code name} or {@code value} is {@code null}
     */
    public HttpHeadersBuilder header(String name, String value) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(value, "value");
        String cleanName = sanitizeHeaderName(name);
        String cleanValue = sanitizeHeaderValue(value);
        headers.put(cleanName, cleanValue);
        return this;
    }

    /**
     * Sets the {@code Content-Type} header.
     *
     * @param mimeType the media type (and optional parameters such as {@code charset=utf-8})
     * @return this builder instance
     */
    public HttpHeadersBuilder contentType(String mimeType) {
        return header("Content-Type", mimeType);
    }

    /**
     * Sets the {@code Content-Length} header in bytes.
     *
     * @param length the body length in bytes (must be non-negative)
     * @return this builder instance
     * @throws IllegalArgumentException if {@code length} is negative
     */
    public HttpHeadersBuilder contentLength(long length) {
        if (length < 0) {
            throw new IllegalArgumentException("Content-Length cannot be negative: " + length);
        }
        return header("Content-Length", Long.toString(length));
    }

    /**
     * Sets the {@code Connection} header to either {@code close} or {@code keep-alive}.
     *
     * @param close {@code true} to close the connection after the response, {@code false} to keep it
     *              alive
     * @return this builder instance
     */
    public HttpHeadersBuilder connectionClose(boolean close) {
        return header("Connection", close ? "close" : "keep-alive");
    }

    /**
     * Sets the {@code Date} header to the current UTC timestamp formatted according to RFC 1123.
     *
     * @return this builder instance
     */
    public HttpHeadersBuilder dateNow() {
        return header("Date", RFC_1123_DATE.format(Instant.now()));
    }

    /**
     * Sets the {@code Location} header for redirect responses.
     *
     * @param uri the target URI or path
     * @return this builder instance
     * @throws IllegalArgumentException if {@code uri} is blank or contains invalid characters
     * @throws NullPointerException     if {@code uri} is {@code null}
     */
    public HttpHeadersBuilder location(String uri) {
        Objects.requireNonNull(uri, "uri");
        String cleaned = uri.trim();
        if (cleaned.isEmpty() || containsCtlOrCrLf(cleaned)) {
            throw new IllegalArgumentException("Invalid Location URI: " + uri);
        }
        return header("Location", cleaned);
    }

    /**
     * Returns an unmodifiable snapshot of the headers configured so far.
     *
     * @return an unmodifiable map of header names to values
     */
    public Map<String, String> asMap() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(headers));
    }

    /**
     * Serializes the status line and headers into a raw HTTP header block terminated by a blank
     * CRLF line.
     *
     * @return the formatted raw HTTP headers string
     */
    public String build() {
        StringBuilder sb = new StringBuilder(256);
        sb.append("HTTP/")
                .append(httpVersion)
                .append(' ')
                .append(statusCode)
                .append(' ')
                .append(reasonPhrase)
                .append(CRLF);

        for (Map.Entry<String, String> entry : headers.entrySet()) {
            sb.append(entry.getKey())
                    .append(": ")
                    .append(entry.getValue())
                    .append(CRLF);
        }

        sb.append(CRLF);
        return sb.toString();
    }

    private static String sanitizeHeaderName(String name) {
        String trimmed = name.trim();
        if (trimmed.isEmpty() || containsCtlOrCrLf(trimmed) || trimmed.indexOf(':') >= 0) {
            throw new IllegalArgumentException("Invalid HTTP header name: " + name);
        }
        return trimmed;
    }

    private static String sanitizeHeaderValue(String value) {
        String trimmed = value.trim();
        if (containsCtlOrCrLf(trimmed)) {
            throw new IllegalArgumentException(
                    "Invalid HTTP header value (possible CRLF injection)");
        }
        return trimmed;
    }

    private static String sanitizeToken(String text) {
        String trimmed = text.trim();
        if (trimmed.isEmpty() || containsCtlOrCrLf(trimmed)) {
            throw new IllegalArgumentException("Invalid HTTP text: " + text);
        }
        return trimmed;
    }

    private static boolean containsCtlOrCrLf(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\r' || c == '\n' || (c < 0x20 && c != '\t') || c == 0x7F) {
                return true;
            }
        }
        return false;
    }
}