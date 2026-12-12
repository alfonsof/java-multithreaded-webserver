package webserver;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Manages HTTP responses, handling request routing to static files or directory listings,
 * and generating appropriate HTTP success, redirect, or error responses using the HTTP version
 * from the incoming request.
 *
 * @author Alfonso Fernandez-Barandiaran
 */
public class Response {

    private static final Pattern REQUEST_LINE_ACCEPTED =
            Pattern.compile("(GET|HEAD) ([^ ]+) HTTP/(\\d\\.\\d)");
    private static final int REQUEST_LINE_ACCEPTED_MATCH_GROUP_METHOD = 1;
    private static final int REQUEST_LINE_ACCEPTED_MATCH_GROUP_REQUEST_URI = 2;
    private static final int REQUEST_LINE_ACCEPTED_MATCH_GROUP_HTTP_VERSION = 3;
    private static final String DEFAULT_HTTP_VERSION = "1.1";
    private static final String INDEX_FILE = "index.html";
    private static final String SERVER_NAME = "JavaWebServer";
    private static final String TEXT_HTML_TYPE_TEXT = "text/html";
    private static final String UNKNOWN_STATUS_PHRASE = "Unknown Status";
    private static final Logger logger = LoggerFactory.getLogger(Response.class);
    private static final Map<String, String> mapMime;
    private final ServerSettings serverSettings;
    private final Request request;
    private final OutputStream output;
    private final Writer writer;
    private boolean headRequest = false;  // true while answering a HEAD request: its error responses have no body

    private static final Map<Integer, String> HTTP_STATUS_PHRASES = Map.ofEntries(
            Map.entry(200, "OK"),
            Map.entry(301, "Moved Permanently"),
            Map.entry(400, "Bad Request"),
            Map.entry(403, "Forbidden"),
            Map.entry(404, "Not Found"),
            Map.entry(405, "Method Not Allowed"),
            Map.entry(408, "Request Timeout"),
            Map.entry(500, "Internal Server Error"),
            Map.entry(501, "Not Implemented")
    );

    static {
        mapMime = new ConcurrentHashMap<>();
        mapMime.put("html", TEXT_HTML_TYPE_TEXT);
        mapMime.put("htm",  TEXT_HTML_TYPE_TEXT);
        mapMime.put("css",  "text/css");
        mapMime.put("gif",  "image/gif");
        mapMime.put("jpeg", "image/jpeg");
        mapMime.put("jpg",  "image/jpeg");
        mapMime.put("png",  "image/png");
        mapMime.put("js",   "application/javascript");
        mapMime.put("xml",  "application/xml");
        mapMime.put("pdf",  "application/pdf");
    }

    /**
     * Constructs a new {@code Response} instance.
     *
     * @param serverSettings settings of the web server
     * @param request        the client HTTP request
     * @param output         output stream for the response body
     * @param writer         buffered writer for response headers and text
     */
    public Response(ServerSettings serverSettings, Request request,
                    OutputStream output, Writer writer) {
        this.serverSettings = serverSettings;
        this.request = request;
        this.output = output;
        this.writer = writer;
    }

    /**
     * Processes the HTTP request, determines whether to serve a file, the index file of a
     * directory ({@code index.html}), a directory listing (only when the directory has no
     * index file and directory listing is allowed), a redirect, or handle validation errors and
     * unsupported versions, and writes the response using the request's HTTP version.
     *
     * @throws IOException if an input or output exception occurs during response generation
     */
    public void writeResponse() throws IOException {
        Matcher requestLineMatcher = REQUEST_LINE_ACCEPTED.matcher(request.getRequestLine());

        if (requestLineMatcher.matches()) {  // Request Line accepted
            String method = requestLineMatcher.group(REQUEST_LINE_ACCEPTED_MATCH_GROUP_METHOD);
            String requestUri = requestLineMatcher.group(REQUEST_LINE_ACCEPTED_MATCH_GROUP_REQUEST_URI);
            String httpVersion = requestLineMatcher.group(REQUEST_LINE_ACCEPTED_MATCH_GROUP_HTTP_VERSION);
            headRequest = "HEAD".equals(method);  // From here on, an error response to a HEAD request has no body

            if (!isHttpVersionImplemented(httpVersion)) {  // http version not implemented
                writeHttpVersionNotImplementedResponse(writer, httpVersion);
                return;
            }

            logger.trace("Request Uri: {}", requestUri);
            final String rawPath = uriPath(requestUri);  // Path as sent by the client, without query string or fragment
            final String query = uriQuery(requestUri);
            final String path = percentDecode(rawPath);  // Path with the %xx escapes decoded
            logger.trace("Request path: {}", path);
            if (path.indexOf('\0') >= 0) {  // Null character (it can also come from %00)
                writePathNotExistResponse(writer, httpVersion);
                return;
            }

            final File f = fileAndPath(path);

            if (isOutsideDocumentRoot(f)) {  // Path traversal: ".." segments leading out of the document root
                writeForbiddenResponse(writer, httpVersion);
                return;
            }

            if (!pathExist(f)) {  // Path not exist
                writePathNotExistResponse(writer, httpVersion);
                return;
            }

            if (isHiddenPath(f)) {  // Hidden file or directory, or inside a hidden directory
                writeFileKOResponse(writer, httpVersion);
                return;
            }

            if (f.isDirectory()) {
                if (!rawPath.endsWith("/")) {
                    writeMovedPermanentlyResponse(
                            writer, httpVersion, directoryRedirectLocation(rawPath, query), request);
                    return;
                }
                final File indexFile = new File(f, INDEX_FILE);

                if (fileExists(indexFile)) {  // Serve the directory index file
                    writeFileOKResponse(writer, httpVersion, method, output, indexFile);
                } else if (serverSettings.getDirectoryListing()) {  // No index file: serve directory listing
                    writeDirectoryListingResponse(writer, httpVersion, method, output, f, path);
                } else {  // No index file and directory listing not allowed
                    writeFileKOResponse(writer, httpVersion);
                }
            } else if (fileExists(f)) {  // Serve file
                writeFileOKResponse(writer, httpVersion, method, output, f);
            } else {  // File not exist
                writeFileKOResponse(writer, httpVersion);
            }

        } else {  // Request Line not accepted
            writeNotImplementedResponse(writer);
        }
    }

    /**
     * Writes an HTTP Bad Request (400) error response to the client using the default HTTP/1.1
     * version.
     *
     * @param writer buffer for the response
     * @throws IOException if an input or output exception occurs
     */
    public void writeBadRequestResponse(Writer writer) throws IOException {
        writeHttpError(writer, DEFAULT_HTTP_VERSION, 400);
        writer.flush();
    }

    /**
     * Writes an HTTP Request Timeout (408) error response to the client using the default
     * HTTP/1.1 version.
     *
     * @param writer buffer for the response
     * @throws IOException if an input or output exception occurs
     */
    public void writeRequestTimeoutResponse(Writer writer) throws IOException {
        writeHttpError(writer, DEFAULT_HTTP_VERSION, 408);
        writer.flush();
    }

    /**
     * Writes an HTTP Internal Server Error (500) response to the client using the default
     * HTTP/1.1 version.
     *
     * @param writer buffer for the response
     * @throws IOException if an input or output exception occurs
     */
    public void writeServerErrorResponse(Writer writer) throws IOException {
        writeHttpError(writer, DEFAULT_HTTP_VERSION, 500);
        writer.flush();
    }

    /**
     * Resolves the HTTP version to use in the response status line, falling back to
     * {@code "1.1"} if the incoming version string is {@code null} or empty.
     *
     * @param httpVersion the HTTP version string from the request, or {@code null}/empty
     * @return the effective HTTP version string
     */
    private String effectiveHttpVersion(String httpVersion) {
        return (httpVersion == null || httpVersion.isEmpty()) ? DEFAULT_HTTP_VERSION : httpVersion;
    }

    /**
     * Looks up the reason phrase for a given HTTP status code, falling back to
     * {@code "Unknown Status"} if the code is not registered.
     *
     * @param statusCode the HTTP status code
     * @return the reason phrase associated with {@code statusCode}
     */
    private String reasonPhraseFor(int statusCode) {
        return HTTP_STATUS_PHRASES.getOrDefault(statusCode, UNKNOWN_STATUS_PHRASE);
    }

    /**
     * Formats a status code and its reason phrase as {@code "<code> <reason phrase>"}.
     *
     * @param statusCode the HTTP status code
     * @return the formatted status string
     */
    private String formatStatus(int statusCode) {
        return statusCode + " " + reasonPhraseFor(statusCode);
    }

    /**
     * Writes a response indicating that the requested HTTP version is not supported or implemented,
     * preserving the requested HTTP version in the status line.
     *
     * @param writer      buffer for the response
     * @param httpVersion the unsupported HTTP version string from the request
     * @throws IOException if an input or output exception occurs
     */
    private void writeHttpVersionNotImplementedResponse(Writer writer, String httpVersion)
            throws IOException {
        writeHttpError(writer, httpVersion, 501);
        writer.flush();
    }

    /**
     * Writes a Bad Request (400) response when the requested path is invalid or its parent path
     * does not exist, using the request's HTTP version.
     *
     * @param writer      buffer for the response
     * @param httpVersion the HTTP version used in the request
     * @throws IOException if an input or output exception occurs
     */
    private void writePathNotExistResponse(Writer writer, String httpVersion)
            throws IOException {
        writeHttpError(writer, httpVersion, 400);
        writer.flush();
    }

    /**
     * Generates and writes an HTML directory listing response for the specified directory using the
     * request's HTTP version. The body is always written as UTF-8 and the {@code Content-Length}
     * reflects its byte length. For a {@code HEAD} request only the headers are written.
     *
     * @param writer      buffer for the response headers
     * @param httpVersion the HTTP version used in the request
     * @param method      the HTTP request method (e.g., {@code GET}, {@code HEAD})
     * @param output      output stream to write the body
     * @param f           the directory file object
     * @param requestUri  the requested URI path used to build the index heading
     * @throws IOException if an input or output exception occurs
     */
    private void writeDirectoryListingResponse(Writer writer, String httpVersion, String method,
                                               OutputStream output, File f, String requestUri)
            throws IOException {
        final String buffer = buildDirectoryList(f, requestUri);
        final byte[] body = buffer.getBytes(StandardCharsets.UTF_8);
        logger.trace("Directory to listing: {}", f.getName());
        logger.trace("Directory Listing buffer: {}", buffer);
        logger.trace("Directory Listing length: {}", body.length);

        int statusCode = 200;
        String reasonPhrase = reasonPhraseFor(statusCode);
        String statusText = formatStatus(statusCode);
        String rawHeaders = new HttpHeadersBuilder()
                .httpVersion(effectiveHttpVersion(httpVersion))
                .status(statusCode, reasonPhrase)
                .dateNow()
                .header("Server", SERVER_NAME)
                .contentType("text/html; charset=UTF-8")
                .contentLength(body.length)
                .connectionClose(true)
                .build();

        logger.trace("Response Headers: {}", rawHeaders);
        writer.append(rawHeaders);
        writer.flush();
        if (method != null && !"HEAD".equals(method)) {
            output.write(body);
            output.flush();
        }
        logger.info(" {} -> {}", request.getRequestLine(), statusText);
    }

    /**
     * Writes a successful HTTP 200 OK response containing the requested file content, using the
     * request's HTTP version.
     *
     * @param writer      buffer for the response headers
     * @param httpVersion the HTTP version used in the request
     * @param method      the HTTP request method (e.g., {@code GET}, {@code HEAD})
     * @param output      output stream to write the file binary body
     * @param f           the file to be served
     * @throws IOException if an input or output exception occurs
     */
    private void writeFileOKResponse(Writer writer, String httpVersion, String method,
                                     OutputStream output, File f) throws IOException {
        logger.trace("Serving: {}", f.getName());
        int statusCode = 200;
        String reasonPhrase = reasonPhraseFor(statusCode);
        String statusText = formatStatus(statusCode);
        String rawHeaders = new HttpHeadersBuilder()
                .httpVersion(effectiveHttpVersion(httpVersion))
                .status(statusCode, reasonPhrase)
                .dateNow()
                .header("Server", SERVER_NAME)
                .contentType(getMimeTypeByExtension(f))
                .contentLength(f.length())
                .connectionClose(true)
                .build();

        logger.trace("Response Headers: {}", rawHeaders);
        writer.append(rawHeaders);
        writer.flush();
        if (method != null && !"HEAD".equals(method)) {
            writeBody(output, f);
        }
        writer.flush();
        logger.info("{} -> {}", request.getRequestLine(), statusText);
    }

    /**
     * Writes an HTTP 404 Not Found error response when the requested file does not exist or is
     * hidden, using the request's HTTP version.
     *
     * @param writer      buffer for the response
     * @param httpVersion the HTTP version used in the request
     * @throws IOException if an input or output exception occurs
     */
    private void writeFileKOResponse(Writer writer, String httpVersion)
            throws IOException {
        writeHttpError(writer, httpVersion, 404);
        writer.flush();
    }

    /**
     * Writes an HTTP 403 Forbidden error response, used for path traversal attempts, using the
     * request's HTTP version.
     *
     * @param writer      buffer for the response
     * @param httpVersion the HTTP version used in the request
     * @throws IOException if an input or output exception occurs
     */
    private void writeForbiddenResponse(Writer writer, String httpVersion)
            throws IOException {
        writeHttpError(writer, httpVersion, 403);
        writer.flush();
    }

    /**
     * Writes an HTTP 501 Not Implemented response for unsupported or malformed request lines, using
     * the default HTTP/1.1 version.
     *
     * @param writer  buffer for the response
     * @throws IOException if an input or output exception occurs
     */
    private void writeNotImplementedResponse(Writer writer) throws IOException {
        writeHttpError(writer, DEFAULT_HTTP_VERSION, 501);
        writer.flush();
    }

    /**
     * Writes the binary file body content to the output stream.
     *
     * @param os the output stream to write data into
     * @param f  the file whose content is being written
     * @throws IOException if an input or output exception occurs
     */
    private void writeBody(OutputStream os, File f) throws IOException {
        try (InputStream is = new FileInputStream(f)) {
            byte[] buffer = new byte[serverSettings.getFileBufferSize()];
            while (is.available() > 0) {
                int read = is.read(buffer);
                os.write(buffer, 0, read);
            }
        }
    }

    /**
     * Formats and writes an HTTP error response using the specified HTTP version and status code,
     * including headers ({@code Content-Type}, {@code Connection}, {@code Content-Length}) and an
     * HTML body. For a {@code HEAD} request the headers are identical to {@code GET} but the body
     * is omitted.
     *
     * @param writer      buffer for the response
     * @param httpVersion the HTTP version string from the request, or {@code null}/empty for default
     * @param statusCode  the HTTP error status code
     * @throws IOException if an input or output exception occurs
     */
    private void writeHttpError(Writer writer, String httpVersion, int statusCode)
            throws IOException {
        String reasonPhrase = reasonPhraseFor(statusCode);
        String statusText = formatStatus(statusCode);
        String displayText = escapeHtml(statusText);

        // The body is pure ASCII (status text and digits), so its length in characters is its length in bytes
        final StringBuilder body = new StringBuilder();
        body.append("<html><title>").append(displayText).append("</title><body>");
        body.append("<h1>").append(displayText).append("</h1>");
        body.append("</body></html>");

        String rawHeaders = new HttpHeadersBuilder()
                .httpVersion(effectiveHttpVersion(httpVersion))
                .status(statusCode, reasonPhrase)
                .dateNow()
                .header("Server", SERVER_NAME)
                .contentType(TEXT_HTML_TYPE_TEXT)
                .contentLength(body.toString().getBytes(StandardCharsets.UTF_8).length)
                .connectionClose(true)
                .build();

        logger.trace("Response Headers: {}", rawHeaders);
        writer.append(rawHeaders);

        if (!headRequest) {  // The response to a HEAD request has the headers only
            writer.append(body);
        }

        logger.info("{} -> {}", request.getRequestLine(), statusText);
    }

    /**
     * Checks if the specified HTTP version is supported by the server (HTTP/1.0 or HTTP/1.1).
     *
     * @param httpVersion the HTTP version string to check
     * @return {@code true} if implemented; {@code false} otherwise
     */
    private boolean isHttpVersionImplemented(String httpVersion) {
        return "1.0".equals(httpVersion) || "1.1".equals(httpVersion);
    }

    /**
     * Resolves the requested URI path into a file below the server's document root. The {@code ".."}
     * and {@code "."} segments are resolved here (a name such as {@code a..b.txt} is not touched), so
     * the result can lie outside the document root: callers must check {@link #isOutsideDocumentRoot(File)}
     * before using it.
     *
     * @param path the requested URI path, already percent-decoded
     * @return the resolved {@link File} object
     */
    private File fileAndPath(String path) {
        String modifiedPath = path;

        while (modifiedPath.startsWith("/")) {  // Strip off leading slashes
            modifiedPath = modifiedPath.substring(1);
        }
        final File file = new File(serverSettings.getDocumentRoot(), modifiedPath);
        try {
            return file.toPath().normalize().toFile();  // Resolve ".." and "." segments
        } catch (InvalidPathException e) {
            return file;  // A name the file system cannot represent: the later checks answer 404
        }
    }

    /**
     * Retrieves the parent directory absolute path of a given file.
     *
     * @param file the file object
     * @return the parent directory path string
     */
    private String getStrPath(File file) {
        String absolutePath = file.getAbsolutePath();

        return absolutePath.substring(0, absolutePath.lastIndexOf(File.separator));
    }

    /**
     * Verifies whether the parent path of the given file exists.
     *
     * @param file the file object to check
     * @return {@code true} if the path exists; {@code false} otherwise
     */
    private boolean pathExist(File file) {
        String strPath = getStrPath(file);
        File filePath = new File(strPath);
        return !(!filePath.exists() && !filePath.isDirectory());
    }

    /**
     * Checks if a file exists, is a standard file (not a directory), and is not hidden.
     *
     * @param f the file to check
     * @return {@code true} if it's a valid readable file; {@code false} otherwise
     */
    private boolean fileExists(File f) {
        return f.exists() && f.isFile() && !f.isHidden();
    }

    /**
     * Builds the Location of the redirect that adds the trailing slash to a directory URL.
     * Leading slashes (and backslashes, which browsers treat as slashes) are collapsed into a
     * single {@code '/'}, so the Location can never become a protocol-relative URL such as
     * {@code //host/}, which a browser would follow to another server.
     * <p>
     * The path is kept exactly as the client sent it (still percent-encoded) and the query
     * string, if any, is preserved.
     *
     * @param rawPath the requested path, without query string, as sent by the client
     * @param query   the query string without the leading {@code '?'}, or an empty string
     * @return the location, starting with a single {@code '/'} and ending with {@code '/'}
     *         (just {@code "/"} for an empty path), followed by the query string if there was one
     */
    private String directoryRedirectLocation(String rawPath, String query) {
        String path = rawPath;

        while (path.startsWith("/") || path.startsWith("\\")) {
            path = path.substring(1);
        }
        final String location = path.isEmpty() ? "/" : "/" + path + "/";
        return query.isEmpty() ? location : location + "?" + query;
    }

    /**
     * Checks whether a single file or directory is hidden: its name starts with a dot, or the
     * operating system flags it as hidden. Both tests are needed because on Windows
     * {@link File#isHidden()} only looks at the hidden attribute and ignores dot names.
     *
     * @param entry the file or directory to check
     * @return {@code true} if it is hidden; {@code false} otherwise
     */
    private boolean isHiddenEntry(File entry) {
        return entry.getName().startsWith(".") || entry.isHidden();
    }

    /**
     * Checks whether a path is hidden or lies inside a hidden directory. Only the part below the
     * document root is checked, so a document root that itself lives in a hidden directory still works.
     *
     * @param f the file or directory to check
     * @return {@code true} if it, or any directory above it inside the document root, is hidden;
     *         also {@code true} if the path is not valid or is outside the document root
     */
    private boolean isHiddenPath(File f) {
        try {
            final Path root =
                    new File(serverSettings.getDocumentRoot()).toPath().toAbsolutePath().normalize();
            final Path path = f.toPath().toAbsolutePath().normalize();
            if (!path.startsWith(root)) {
                return true;  // Outside the document root: never served
            }
            Path current = root;
            for (Path part : root.relativize(path)) {
                current = current.resolve(part);
                if (!part.toString().isEmpty() && isHiddenEntry(current.toFile())) {
                    return true;
                }
            }
            return false;
        } catch (InvalidPathException e) {
            logger.trace("Invalid path: {}", f, e);
            return true;  // A name the file system cannot represent can not be served either
        }
    }

    /**
     * Checks whether a path escapes the document root once its {@code ".."} segments are resolved
     * (path traversal). Only whole {@code ".."} segments count, and one that stays inside the
     * document root is allowed. Symbolic links are not resolved.
     *
     * @param f the file or directory to check
     * @return {@code true} if the path lies outside the document root; {@code false} otherwise
     */
    private boolean isOutsideDocumentRoot(File f) {
        try {
            final Path root =
                    new File(serverSettings.getDocumentRoot()).toPath().toAbsolutePath().normalize();
            return !f.toPath().toAbsolutePath().normalize().startsWith(root);
        } catch (InvalidPathException e) {
            return false;  // Not representable, so it cannot be traversal: the later checks answer 404
        }
    }

    /**
     * Returns the path part of a request URI: everything before the first {@code '?'} or {@code '#'}.
     *
     * @param requestUri the request URI as sent by the client
     * @return the path, still percent-encoded
     */
    private String uriPath(String requestUri) {
        int end = requestUri.length();

        for (int i = 0; i < requestUri.length(); i++) {
            final char c = requestUri.charAt(i);
            if (c == '?' || c == '#') {
                end = i;
                break;
            }
        }
        return requestUri.substring(0, end);
    }

    /**
     * Returns the query string of a request URI: what follows the first {@code '?'}, up to a
     * {@code '#'} if there is one.
     *
     * @param requestUri the request URI as sent by the client
     * @return the query string without the leading {@code '?'}, or an empty string if there is none
     */
    private String uriQuery(String requestUri) {
        final int hash = requestUri.indexOf('#');
        final String withoutFragment = hash < 0 ? requestUri : requestUri.substring(0, hash);
        final int question = withoutFragment.indexOf('?');

        return question < 0 ? "" : withoutFragment.substring(question + 1);
    }

    /**
     * Decodes the {@code %xx} escapes of a URI path as UTF-8. A {@code '+'} stays a plus sign
     * (it only means a space in form data, not in paths). A malformed escape such as {@code %zz}
     * is kept as it is, and invalid UTF-8 is replaced by the Unicode replacement character.
     * It must be applied once, and before removing the {@code ".."} sequences, so an encoded
     * {@code %2e%2e} cannot get past that check.
     *
     * @param text the percent-encoded path
     * @return the decoded path
     */
    private String percentDecode(String text) {
        if (text.indexOf('%') < 0) {
            return text;
        }
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream(text.length());
        int i = 0;

        while (i < text.length()) {
            if (text.charAt(i) == '%' && i + 2 < text.length()) {
                final int high = hexValue(text.charAt(i + 1));
                final int low = hexValue(text.charAt(i + 2));
                if (high >= 0 && low >= 0) {
                    bytes.write((high << 4) | low);
                    i += 3;
                    continue;
                }
            }
            final int codePoint = text.codePointAt(i);
            final byte[] encoded =
                    new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8);
            bytes.write(encoded, 0, encoded.length);
            i += Character.charCount(codePoint);
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }

    /**
     * Returns the value of an ASCII hexadecimal digit.
     *
     * @param c the character
     * @return 0 to 15, or -1 if the character is not an ASCII hexadecimal digit
     */
    private int hexValue(char c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        }
        if (c >= 'A' && c <= 'F') {
            return c - 'A' + 10;
        }
        return -1;
    }

    /**
     * Percent-encodes a file name so it can be used as a link: it is encoded as UTF-8 and every
     * byte except the unreserved characters ({@code A-Z a-z 0-9 - . _ ~}) becomes {@code %XX}.
     *
     * @param name the file or directory name
     * @return the encoded name
     */
    private String percentEncode(String name) {
        final StringBuilder encoded = new StringBuilder();

        for (byte b : name.getBytes(StandardCharsets.UTF_8)) {
            final int value = b & 0xFF;
            if ((value >= 'A' && value <= 'Z') || (value >= 'a' && value <= 'z')
                    || (value >= '0' && value <= '9')
                    || value == '-' || value == '.' || value == '_' || value == '~') {
                encoded.append((char) value);
            } else {
                encoded.append('%')
                        .append(Character.toUpperCase(Character.forDigit(value >> 4, 16)))
                        .append(Character.toUpperCase(Character.forDigit(value & 0xF, 16)));
            }
        }
        return encoded.toString();
    }

    /**
     * Determines the MIME type of a file based on its file extension.
     *
     * @param f the file object
     * @return the corresponding MIME type string, or an empty string if unknown
     */
    private String getMimeTypeByExtension(File f) {
        String fileName = f.getName();
        String extension = fileName.substring(fileName.lastIndexOf('.') + 1);

        String mimeType = mapMime.get(extension);
        logger.trace("Extension file: {}", extension);
        logger.trace("Mime type: {}", mimeType);
        if (mimeType != null) {
            return mimeType;
        } else {  // unknown mime type of file
            // Omit the type in order to allow the recipient to guess the type instead of using Arbitrary binary data: "application/octet-stream"
            return "";
        }
    }

    /**
     * Builds an HTML string representing the directory listing for the given folder.
     *
     * @param dir        the directory file object
     * @param requestUri the requested URI path shown in the index title and heading
     * @return the HTML formatted directory listing string
     */
    private String buildDirectoryList(File dir, String requestUri) {
        String normalizedUri = (requestUri == null || requestUri.isEmpty())
                ? "/"
                : (requestUri.endsWith("/") ? requestUri : requestUri + "/");
        DateTimeFormatter formatter = DateTimeFormatter
                .ofPattern("yyyy-MM-dd HH:mm")
                .withZone(ZoneId.systemDefault());

        StringBuilder buffer = new StringBuilder();
        buffer.append("<html>\n<head><title>Index of ")
                .append(escapeHtml(normalizedUri))
                .append("</title>\n");
        buffer.append("<style>\n");
        buffer.append("body { font-family: sans-serif; }\n");
        buffer.append("table { border-collapse: collapse; }\n");
        buffer.append("th, td { padding: 4px 24px 4px 0; text-align: left; white-space: nowrap; }\n");
        buffer.append("th:last-child, td:last-child { text-align: right; padding-right: 0; }\n");
        buffer.append("</style>\n</head>\n<body>\n");
        buffer.append("<h1>Index of ").append(escapeHtml(normalizedUri)).append("</h1>\n");
        buffer.append("<table>\n");
        buffer.append("<thead><tr><th>Name</th><th>Last modified</th><th>Size</th></tr></thead>\n");
        buffer.append("<tbody>\n");
        buffer.append("<tr><td><a href=\"../\">../</a></td><td></td><td>-</td></tr>\n");

        File[] entries = dir.listFiles();
        if (entries != null) {
            Arrays.sort(entries, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
            for (File entry : entries) {
                if (isHiddenEntry(entry)) {
                    continue;
                }
                String name = entry.getName();
                String href = percentEncode(name) + (entry.isDirectory() ? "/" : "");
                String label = entry.isDirectory() ? name + "/" : name;
                String lastModified = formatter.format(Instant.ofEpochMilli(entry.lastModified()));
                String size = entry.isDirectory() ? "-" : formatFileSize(entry.length());

                buffer.append("<tr>")
                        .append("<td><a href=\"").append(escapeHtml(href)).append("\">")
                        .append(escapeHtml(label)).append("</a></td>")
                        .append("<td>").append(lastModified).append("</td>")
                        .append("<td>").append(size).append("</td>")
                        .append("</tr>\n");
            }
        }

        buffer.append("</tbody>\n</table>\n");
        buffer.append("<hr><i>").append(formatter.format(Instant.now())).append("</i>\n");
        buffer.append("</body>\n</html>\n");

        return buffer.toString();
    }

    /**
     * Formats a byte count into a human-readable size string in bytes or kilobytes.
     *
     * @param bytes the file size in bytes
     * @return the formatted size string (e.g., {@code "23.0 KB"} or {@code "512 B"})
     */
    private String formatFileSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        return String.format(Locale.ROOT, "%.1f KB", kb);
    }

    /**
     * Escapes special HTML characters in a string to prevent malformed markup or XSS in directory listings.
     *
     * @param text the raw text to escape
     * @return the HTML-escaped string
     */
    private String escapeHtml(String text) {
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    /**
     * Writes an HTTP 301 Moved Permanently redirect response to normalize directory URLs with a
     * trailing slash, using the request's HTTP version.
     *
     * @param writer      buffer for the response
     * @param httpVersion the HTTP version used in the request
     * @param location    the target location URI ending with '/'
     * @param request     the client request object
     * @throws IOException if an input or output exception occurs
     */
    private void writeMovedPermanentlyResponse(Writer writer, String httpVersion, String location,
                                               Request request) throws IOException {
        int statusCode = 301;
        String reasonPhrase = reasonPhraseFor(statusCode);
        String rawHeaders = new HttpHeadersBuilder()
                .httpVersion(effectiveHttpVersion(httpVersion))
                .status(statusCode, reasonPhrase)
                .dateNow()
                .header("Server", SERVER_NAME)
                .location(location)
                .contentLength(0)
                .connectionClose(true)
                .build();

        writer.append(rawHeaders);
        writer.flush();
        logger.info("{} -> {} ({})", request.getRequestLine(), formatStatus(statusCode), location);
    }
}