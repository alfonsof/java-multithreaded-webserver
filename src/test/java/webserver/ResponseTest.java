package webserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for {@link Response} using JUnit 5 and Mockito.
 */
class ResponseTest {

    private static final String STATUS_200_OK = "200 OK";
    private static final String STATUS_301_MOVED_PERMANENTLY = "301 Moved Permanently";
    private static final String STATUS_400_BAD_REQUEST = "400 Bad Request";
    private static final String STATUS_403_FORBIDDEN = "403 Forbidden";
    private static final String STATUS_404_NOT_FOUND = "404 Not Found";
    private static final String STATUS_408_REQUEST_TIMEOUT = "408 Request Timeout";
    private static final String STATUS_500_INTERNAL_SERVER_ERROR = "500 Internal Server Error";
    private static final String STATUS_501_NOT_IMPLEMENTED = "501 Not Implemented";

    @TempDir
    Path tempDocRoot;

    private ServerSettings serverSettings;
    private Request request;
    private ByteArrayOutputStream outputStream;
    private StringWriter writer;
    private Response response;

    @BeforeEach
    void setUp() {
        serverSettings = mock(ServerSettings.class);
        request = mock(Request.class);
        outputStream = new ByteArrayOutputStream();
        writer = new StringWriter();

        when(serverSettings.getDocumentRoot()).thenReturn(tempDocRoot.toString());
        when(serverSettings.getFileBufferSize()).thenReturn(1024);
        when(serverSettings.getDirectoryListing()).thenReturn(false);

        response = new Response(serverSettings, request, outputStream, writer);
    }

    @Test
    void writeResponse_ValidGetHtmlFile_Writes200OkAndBody() throws IOException {
        String htmlContent = "<html><body>Hello World</body></html>";
        Files.writeString(tempDocRoot.resolve("index.html"), htmlContent, StandardCharsets.UTF_8);
        when(request.getRequestLine()).thenReturn("GET /index.html HTTP/1.1");

        response.writeResponse();

        String headers = writer.toString();
        String body = outputStream.toString(StandardCharsets.UTF_8);

        assertTrue(headers.startsWith("HTTP/1.1 " + STATUS_200_OK + "\r\n"));
        assertTrue(headers.contains("Content-Type: text/html\r\n"));
        assertTrue(headers.contains("Content-Length: " + htmlContent.length() + "\r\n"));
        assertTrue(headers.contains("Connection: close\r\n"));
        assertEquals(htmlContent, body);
    }

    @Test
    void writeResponse_ValidHeadRequest_WritesHeadersWithoutBody() throws IOException {
        String cssContent = "body { color: red; }";
        Files.writeString(tempDocRoot.resolve("style.css"), cssContent, StandardCharsets.UTF_8);
        when(request.getRequestLine()).thenReturn("HEAD /style.css HTTP/1.0");

        response.writeResponse();

        String headers = writer.toString();
        String body = outputStream.toString(StandardCharsets.UTF_8);

        assertTrue(headers.startsWith("HTTP/1.0 " + STATUS_200_OK + "\r\n"));
        assertTrue(headers.contains("Content-Type: text/css\r\n"));
        assertTrue(headers.contains("Content-Length: " + cssContent.length() + "\r\n"));
        assertEquals("", body);
    }

    @Test
    void writeResponse_DirectoryListingEnabled_WritesHtmlDirectoryListing() throws IOException {
        when(serverSettings.getDirectoryListing()).thenReturn(true);
        Path subDir = Files.createDirectory(tempDocRoot.resolve("docs"));
        Files.createDirectory(subDir.resolve("nestedFolder"));
        Files.writeString(subDir.resolve("guide.pdf"), "PDF content", StandardCharsets.UTF_8);
        when(request.getRequestLine()).thenReturn("GET /docs/ HTTP/1.1");

        response.writeResponse();

        String headers = writer.toString();
        String body = outputStream.toString(StandardCharsets.UTF_8);

        assertTrue(headers.startsWith("HTTP/1.1 " + STATUS_200_OK + "\r\n"));
        assertTrue(headers.contains("Content-Type: text/html; charset=UTF-8\r\n"));
        assertTrue(headers.contains("Content-Length: " + outputStream.size() + "\r\n"));
        assertTrue(body.contains("<title>Index of /docs/</title>"));
        assertTrue(body.contains("<h1>Index of /docs/</h1>"));
        assertTrue(body.contains("<th>Name</th><th>Last modified</th><th>Size</th>"));
        assertTrue(body.contains("<a href=\"../\">../</a>"));
        assertTrue(body.contains("<a href=\"nestedFolder/\">nestedFolder/</a>"));
        assertTrue(body.contains("<a href=\"guide.pdf\">guide.pdf</a>"));
    }

    @Test
    void writeResponse_DirectoryListingDisabled_Writes404NotFound() throws IOException {
        when(serverSettings.getDirectoryListing()).thenReturn(false);
        Files.createDirectory(tempDocRoot.resolve("privateDir"));
        when(request.getRequestLine()).thenReturn("GET /privateDir/ HTTP/1.1");

        response.writeResponse();

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + STATUS_404_NOT_FOUND + "\r\n"));
    }

    @Test
    void writeResponse_FileDoesNotExist_Writes404NotFound() throws IOException {
        when(request.getRequestLine()).thenReturn("GET /missing.html HTTP/1.1");

        response.writeResponse();

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + STATUS_404_NOT_FOUND + "\r\n"));
        assertTrue(output.contains("<h1>" + STATUS_404_NOT_FOUND + "</h1>"));
    }

    @Test
    void writeResponse_ParentPathDoesNotExist_Writes400BadRequest() throws IOException {
        when(request.getRequestLine()).thenReturn("GET /nonexistent-folder/file.html HTTP/1.1");

        response.writeResponse();

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + STATUS_400_BAD_REQUEST + "\r\n"));
    }

    @Test
    void writeResponse_UnsupportedHttpVersion_Writes501NotImplemented() throws IOException {
        when(request.getRequestLine()).thenReturn("GET /index.html HTTP/2.0");

        response.writeResponse();

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/2.0 " + STATUS_501_NOT_IMPLEMENTED + "\r\n"));
        assertTrue(output.contains("<h1>" + STATUS_501_NOT_IMPLEMENTED + "</h1>"));
    }

    @Test
    void writeResponse_UnsupportedHttpMethod_Writes501NotImplemented() throws IOException {
        when(request.getRequestLine()).thenReturn("POST /index.html HTTP/1.1");

        response.writeResponse();

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + STATUS_501_NOT_IMPLEMENTED + "\r\n"));
    }

    @Test
    void writeResponse_UnknownFileExtension_OmitsContentTypeValue() throws IOException {
        Files.writeString(tempDocRoot.resolve("data.bin"), "binarydata", StandardCharsets.UTF_8);
        when(request.getRequestLine()).thenReturn("GET /data.bin HTTP/1.1");

        response.writeResponse();

        String headers = writer.toString();
        assertTrue(headers.startsWith("HTTP/1.1 " + STATUS_200_OK + "\r\n"));
        assertTrue(headers.contains("Content-Type: \r\n"));
    }

    @Test
    void writeResponse_PathTraversalAttempt_Writes403ForbiddenAndServesNothing() throws IOException {
        Path docRoot = Files.createDirectory(tempDocRoot.resolve("www"));
        Files.createDirectory(docRoot.resolve("docs"));
        when(serverSettings.getDocumentRoot()).thenReturn(docRoot.toString());
        Files.writeString(tempDocRoot.resolve("secret.txt"), "secret content", StandardCharsets.UTF_8);

        String[] requestLines = {
                "GET /../secret.txt HTTP/1.1",
                "GET /%2e%2e/secret.txt HTTP/1.1",
                "GET /..%2fsecret.txt HTTP/1.1",
                "GET /%2E%2E%2Fsecret.txt HTTP/1.1",
                "GET /docs/../../secret.txt HTTP/1.1",
                "GET /.. HTTP/1.1"
        };
        for (String requestLine : requestLines) {
            String[] result = respond(requestLine);

            assertTrue(result[0].startsWith("HTTP/1.1 " + STATUS_403_FORBIDDEN + "\r\n"), requestLine);
            assertTrue(result[0].contains("Content-Type: text/html\r\n"), requestLine);
            assertTrue(result[0].contains("<h1>" + STATUS_403_FORBIDDEN + "</h1>"), requestLine);
            assertFalse(result[0].contains("secret content"), requestLine);
            assertEquals("", result[1], requestLine);
        }
    }

    @Test
    void writeResponse_DotDotInsideDocumentRoot_ServesFile() throws IOException {
        Files.createDirectory(tempDocRoot.resolve("docs"));
        Files.writeString(tempDocRoot.resolve("page.html"), "page", StandardCharsets.UTF_8);

        String[] result = respond("GET /docs/../page.html HTTP/1.1");

        assertTrue(result[0].startsWith("HTTP/1.1 " + STATUS_200_OK + "\r\n"));
        assertEquals("page", result[1]);
    }

    @Test
    void writeResponse_FileNameContainingDoubleDots_ServesFile() throws IOException {
        Files.writeString(tempDocRoot.resolve("a..b.txt"), "dots", StandardCharsets.UTF_8);

        String[] result = respond("GET /a..b.txt HTTP/1.1");

        assertTrue(result[0].startsWith("HTTP/1.1 " + STATUS_200_OK + "\r\n"));
        assertEquals("dots", result[1]);
    }

    @Test
    void writeBadRequestResponse_Writes400BadRequest() throws IOException {
        response.writeBadRequestResponse(writer);

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + STATUS_400_BAD_REQUEST + "\r\n"));
        assertTrue(output.contains("Content-Type: text/html\r\n"));
        assertTrue(output.contains("Connection: close\r\n"));
        assertTrue(output.contains("Content-Length: "));
        assertTrue(output.contains("\r\n\r\n<html>"));
        assertTrue(output.contains("<h1>" + STATUS_400_BAD_REQUEST + "</h1>"));
    }

    @Test
    void writeRequestTimeoutResponse_Writes408RequestTimeout() throws IOException {
        response.writeRequestTimeoutResponse(writer);

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + STATUS_408_REQUEST_TIMEOUT + "\r\n"));
        assertTrue(output.contains("Content-Type: text/html\r\n"));
        assertTrue(output.contains("Connection: close\r\n"));
        assertTrue(output.contains("Content-Length: "));
        assertTrue(output.contains("\r\n\r\n<html>"));
        assertTrue(output.contains("<h1>" + STATUS_408_REQUEST_TIMEOUT + "</h1>"));
    }

    @Test
    void writeServerErrorResponse_Writes500ServerError() throws IOException {
        response.writeServerErrorResponse(writer);

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + STATUS_500_INTERNAL_SERVER_ERROR + "\r\n"));
        assertTrue(output.contains("Content-Type: text/html\r\n"));
        assertTrue(output.contains("Connection: close\r\n"));
        assertTrue(output.contains("Content-Length: "));
        assertTrue(output.contains("\r\n\r\n<html>"));
        assertTrue(output.contains("<h1>" + STATUS_500_INTERNAL_SERVER_ERROR + "</h1>"));
    }

    @Test
    void writeResponse_DirectoryWithoutTrailingSlash_Writes301MovedPermanentlyWithLocation() throws IOException {
        Files.createDirectory(tempDocRoot.resolve("test-files"));
        when(request.getRequestLine()).thenReturn("GET /test-files HTTP/1.1");

        response.writeResponse();

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + STATUS_301_MOVED_PERMANENTLY + "\r\n"));
        assertTrue(output.contains("Location: /test-files/\r\n"));
        assertTrue(output.contains("Connection: close\r\n"));
        assertTrue(output.contains("Content-Length: 0\r\n"));
        assertTrue(output.endsWith("\r\n\r\n"));
        assertEquals("", outputStream.toString(StandardCharsets.UTF_8));
    }

    @Test
    void writeResponse_DirectoryWithIndexHtmlAndListingEnabled_ServesIndexInsteadOfListing() throws IOException {
        when(serverSettings.getDirectoryListing()).thenReturn(true);
        Path dir = Files.createDirectory(tempDocRoot.resolve("site"));
        Files.writeString(dir.resolve("index.html"), "<h1>Home</h1>", StandardCharsets.UTF_8);

        String[] result = respond("GET /site/ HTTP/1.1");

        assertTrue(result[0].startsWith("HTTP/1.1 " + STATUS_200_OK + "\r\n"));
        assertTrue(result[0].contains("Content-Type: text/html\r\n"));
        assertEquals("<h1>Home</h1>", result[1]);
    }

    @Test
    void writeResponse_DirectoryWithIndexHtmlAndListingDisabled_ServesIndex() throws IOException {
        Path dir = Files.createDirectory(tempDocRoot.resolve("site"));
        Files.writeString(dir.resolve("index.html"), "<h1>Home</h1>", StandardCharsets.UTF_8);

        String[] result = respond("GET /site/ HTTP/1.1");

        assertTrue(result[0].startsWith("HTTP/1.1 " + STATUS_200_OK + "\r\n"));
        assertEquals("<h1>Home</h1>", result[1]);
    }

    @Test
    void writeResponse_QueryStringAndFragment_AreIgnored() throws IOException {
        Files.writeString(tempDocRoot.resolve("index.html"), "home", StandardCharsets.UTF_8);

        assertEquals("home", respond("GET /index.html?x=1 HTTP/1.1")[1]);
        assertEquals("home", respond("GET /index.html?x=1#top HTTP/1.1")[1]);
        assertEquals("home", respond("GET /index.html#top HTTP/1.1")[1]);
    }

    @Test
    void writeResponse_PercentEncodedFileName_ServesFile() throws IOException {
        Files.writeString(tempDocRoot.resolve("my file.txt"), "spaced", StandardCharsets.UTF_8);
        Files.writeString(tempDocRoot.resolve("caf\u00e9.txt"), "coffee", StandardCharsets.UTF_8);

        String[] spaced = respond("GET /my%20file.txt?download=1 HTTP/1.1");
        String[] accent = respond("GET /caf%C3%A9.txt HTTP/1.1");

        assertTrue(spaced[0].startsWith("HTTP/1.1 " + STATUS_200_OK + "\r\n"));
        assertEquals("spaced", spaced[1]);
        assertTrue(accent[0].startsWith("HTTP/1.1 " + STATUS_200_OK + "\r\n"));
        assertEquals("coffee", accent[1]);
    }

    @Test
    void writeResponse_PlusSignInPath_IsNotTurnedIntoSpace() throws IOException {
        Files.writeString(tempDocRoot.resolve("a+b.txt"), "plus", StandardCharsets.UTF_8);

        assertEquals("plus", respond("GET /a+b.txt HTTP/1.1")[1]);
        assertEquals("plus", respond("GET /a%2Bb.txt HTTP/1.1")[1]);
        assertTrue(respond("GET /a%20b.txt HTTP/1.1")[0].startsWith("HTTP/1.1 " + STATUS_404_NOT_FOUND));
    }

    @Test
    void writeResponse_MalformedPercentEscapes_Write404NotFound() throws IOException {
        for (String uri : new String[] {"/%zz", "/50%", "/a%4", "/%FF"}) {
            String[] result = respond("GET " + uri + " HTTP/1.1");

            assertTrue(result[0].startsWith("HTTP/1.1 " + STATUS_404_NOT_FOUND + "\r\n"), uri);
        }
    }

    @Test
    void writeResponse_EncodedNullCharacter_Writes400BadRequest() throws IOException {
        Files.writeString(tempDocRoot.resolve("index.html"), "home", StandardCharsets.UTF_8);

        String[] result = respond("GET /index.html%00.png HTTP/1.1");

        assertTrue(result[0].startsWith("HTTP/1.1 " + STATUS_400_BAD_REQUEST + "\r\n"));
    }

    @Test
    void writeResponse_RedirectKeepsTheQueryString() throws IOException {
        Files.createDirectory(tempDocRoot.resolve("test-files"));

        String[] result = respond("GET /test-files?x=1 HTTP/1.1");

        assertTrue(result[0].startsWith("HTTP/1.1 " + STATUS_301_MOVED_PERMANENTLY + "\r\n"));
        assertTrue(result[0].contains("Location: /test-files/?x=1\r\n"));
    }

    @Test
    void writeResponse_RedirectKeepsThePathPercentEncoded() throws IOException {
        Files.createDirectory(tempDocRoot.resolve("my dir"));

        String[] result = respond("GET /my%20dir HTTP/1.1");

        assertTrue(result[0].contains("Location: /my%20dir/\r\n"));
    }

    @Test
    void writeResponse_RedirectWithLeadingSlashes_NeverProtocolRelativeLocation() throws IOException {
        Files.createDirectory(tempDocRoot.resolve("test-files"));

        for (String uri : new String[] {"//test-files", "///test-files"}) {
            String[] result = respond("GET " + uri + " HTTP/1.1");

            assertTrue(result[0].startsWith("HTTP/1.1 " + STATUS_301_MOVED_PERMANENTLY + "\r\n"), uri);
            assertTrue(result[0].contains("Location: /test-files/\r\n"), uri);
        }
    }

    @Test
    void writeResponse_EmptyPathWithQuery_RedirectsToRootNotToDoubleSlash() throws IOException {
        String[] result = respond("GET ?x=1 HTTP/1.1");

        assertTrue(result[0].startsWith("HTTP/1.1 " + STATUS_301_MOVED_PERMANENTLY + "\r\n"));
        assertTrue(result[0].contains("Location: /?x=1\r\n"));
    }

    @Test
    void writeResponse_HiddenFilesAndDirectories_Write404NotFound() throws IOException {
        Files.writeString(tempDocRoot.resolve(".env"), "SECRET", StandardCharsets.UTF_8);
        Path git = Files.createDirectory(tempDocRoot.resolve(".git"));
        Files.writeString(git.resolve("config"), "[core]", StandardCharsets.UTF_8);
        Path docs = Files.createDirectory(tempDocRoot.resolve("docs"));
        Files.writeString(docs.resolve(".secret"), "SECRET", StandardCharsets.UTF_8);
        when(serverSettings.getDirectoryListing()).thenReturn(true);

        String[] uris = {"/.env", "/.git/config", "/.git/", "/.git", "/docs/.secret", "/%2eenv", "/.git%2fconfig"};
        for (String uri : uris) {
            for (String method : new String[] {"GET", "HEAD"}) {
                String[] result = respond(method + " " + uri + " HTTP/1.1");

                assertTrue(result[0].startsWith("HTTP/1.1 " + STATUS_404_NOT_FOUND + "\r\n"), method + " " + uri);
                assertFalse(result[0].contains("SECRET"), uri);
                assertFalse(result[0].contains("[core]"), uri);
            }
        }
    }

    @Test
    void writeResponse_DirectoryListing_HidesHiddenEntries() throws IOException {
        when(serverSettings.getDirectoryListing()).thenReturn(true);
        Files.writeString(tempDocRoot.resolve("visible.txt"), "v", StandardCharsets.UTF_8);
        Files.writeString(tempDocRoot.resolve(".hidden.txt"), "h", StandardCharsets.UTF_8);
        Files.createDirectory(tempDocRoot.resolve(".git"));

        String[] result = respond("GET / HTTP/1.1");

        assertTrue(result[1].contains("visible.txt"));
        assertFalse(result[1].contains(".hidden.txt"));
        assertFalse(result[1].contains(".git"));
    }

    @Test
    void writeResponse_DirectoryListing_EncodesLinksAndEscapesNames() throws IOException {
        when(serverSettings.getDirectoryListing()).thenReturn(true);
        Path dir = Files.createDirectory(tempDocRoot.resolve("odd names"));
        for (String name : new String[] {"my file.txt", "a#b.txt", "100%.txt", "a&b.txt", "caf\u00e9.txt"}) {
            Files.writeString(dir.resolve(name), "x", StandardCharsets.UTF_8);
        }

        String[] result = respond("GET /odd%20names/ HTTP/1.1");

        assertTrue(result[1].contains("Index of /odd names/"));
        assertTrue(result[1].contains("<a href=\"my%20file.txt\">my file.txt</a>"));
        assertTrue(result[1].contains("<a href=\"a%23b.txt\">a#b.txt</a>"));
        assertTrue(result[1].contains("<a href=\"100%25.txt\">100%.txt</a>"));
        assertTrue(result[1].contains("<a href=\"a%26b.txt\">a&amp;b.txt</a>"));
        assertTrue(result[1].contains("<a href=\"caf%C3%A9.txt\">caf\u00e9.txt</a>"));
    }

    @Test
    void writeResponse_DirectoryListingWithNonAsciiNames_ContentLengthCountsBytes() throws IOException {
        when(serverSettings.getDirectoryListing()).thenReturn(true);
        Path dir = Files.createDirectory(tempDocRoot.resolve("uni"));
        Files.writeString(dir.resolve("caf\u00e9.txt"), "x", StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("\u65e5\u672c\u8a9e.txt"), "x", StandardCharsets.UTF_8);

        String[] result = respond("GET /uni/ HTTP/1.1");

        int bytes = result[1].getBytes(StandardCharsets.UTF_8).length;
        assertTrue(result[1].contains("caf\u00e9.txt"));
        assertTrue(result[1].contains("\u65e5\u672c\u8a9e.txt"));
        assertTrue(bytes > result[1].length());
        assertTrue(result[0].contains("Content-Length: " + bytes + "\r\n"));
    }

    @Test
    void writeResponse_HeadOnDirectoryListing_WritesHeadersWithoutBody() throws IOException {
        when(serverSettings.getDirectoryListing()).thenReturn(true);
        Path dir = Files.createDirectory(tempDocRoot.resolve("docs"));
        Files.writeString(dir.resolve("guide.pdf"), "PDF", StandardCharsets.UTF_8);

        String[] get = respond("GET /docs/ HTTP/1.1");
        String[] head = respond("HEAD /docs/ HTTP/1.1");

        assertTrue(head[0].startsWith("HTTP/1.1 " + STATUS_200_OK + "\r\n"));
        assertEquals("", head[1]);
        assertEquals(headerValue(get[0], "Content-Length"), headerValue(head[0], "Content-Length"));
        assertEquals(headerValue(get[0], "Content-Type"), headerValue(head[0], "Content-Type"));
    }

    @Test
    void writeResponse_HeadRequestEndingInError_WritesSameHeadersAsGetWithoutBody() throws IOException {
        Path docRoot = Files.createDirectory(tempDocRoot.resolve("www"));
        Files.createDirectory(docRoot.resolve("privateDir"));
        Files.writeString(docRoot.resolve(".env"), "SECRET", StandardCharsets.UTF_8);
        when(serverSettings.getDocumentRoot()).thenReturn(docRoot.toString());

        String[][] cases = {
                {"/missing.html", STATUS_404_NOT_FOUND},
                {"/privateDir/", STATUS_404_NOT_FOUND},
                {"/.env", STATUS_404_NOT_FOUND},
                {"/nonexistent-folder/file.html", STATUS_400_BAD_REQUEST},
                {"/index.html%00.png", STATUS_400_BAD_REQUEST},
                {"/../secret.txt", STATUS_403_FORBIDDEN}
        };
        for (String[] c : cases) {
            String uri = c[0];
            String status = c[1];
            String[] get = respond("GET " + uri + " HTTP/1.1");
            String[] head = respond("HEAD " + uri + " HTTP/1.1");

            assertTrue(get[0].startsWith("HTTP/1.1 " + status + "\r\n"), uri);
            assertTrue(get[0].contains("<h1>" + status + "</h1>"), uri);
            assertTrue(head[0].startsWith("HTTP/1.1 " + status + "\r\n"), uri);
            assertTrue(head[0].endsWith("\r\n\r\n"), uri);
            assertFalse(head[0].contains("<html>"), uri);
            assertEquals("", head[1], uri);
            assertEquals(headerValue(get[0], "Content-Length"), headerValue(head[0], "Content-Length"), uri);
            assertEquals(headerValue(get[0], "Content-Type"), headerValue(head[0], "Content-Type"), uri);
            assertEquals("close", headerValue(head[0], "Connection"), uri);
            assertTrue(Integer.parseInt(headerValue(head[0], "Content-Length")) > 0, uri);
        }
    }

    @Test
    void writeResponse_HeadRequestWithUnsupportedHttpVersion_Writes501WithoutBody() throws IOException {
        String[] get = respond("GET /index.html HTTP/2.0");
        String[] head = respond("HEAD /index.html HTTP/2.0");

        assertTrue(get[0].startsWith("HTTP/2.0 " + STATUS_501_NOT_IMPLEMENTED + "\r\n"));
        assertTrue(head[0].startsWith("HTTP/2.0 " + STATUS_501_NOT_IMPLEMENTED + "\r\n"));
        assertTrue(head[0].endsWith("\r\n\r\n"));
        assertFalse(head[0].contains("<html>"));
        assertEquals(headerValue(get[0], "Content-Length"), headerValue(head[0], "Content-Length"));
    }

    @Test
    void writeResponse_ErrorsOfOtherMethods_KeepTheirBody() throws IOException {
        String[] post = respond("POST /index.html HTTP/1.1");
        String[] get = respond("GET /missing.html HTTP/1.1");

        assertTrue(post[0].startsWith("HTTP/1.1 " + STATUS_501_NOT_IMPLEMENTED + "\r\n"));
        assertTrue(post[0].contains("<h1>" + STATUS_501_NOT_IMPLEMENTED + "</h1>"));
        assertTrue(get[0].contains("<h1>" + STATUS_404_NOT_FOUND + "</h1>"));
    }

    @Test
    void writeResponse_Http10Request_UsesHttp10InResponseStatusLine() throws IOException {
        Files.writeString(tempDocRoot.resolve("hello.txt"), "hi", StandardCharsets.UTF_8);

        String[] ok = respond("GET /hello.txt HTTP/1.0");
        String[] notFound = respond("GET /missing.txt HTTP/1.0");

        assertTrue(ok[0].startsWith("HTTP/1.0 " + STATUS_200_OK + "\r\n"));
        assertEquals("hi", ok[1]);
        assertTrue(notFound[0].startsWith("HTTP/1.0 " + STATUS_404_NOT_FOUND + "\r\n"));
    }

    @Test
    void writeResponse_Http10Redirect_UsesHttp10InResponseStatusLine() throws IOException {
        Files.createDirectory(tempDocRoot.resolve("folder"));

        String[] redirect = respond("GET /folder HTTP/1.0");

        assertTrue(redirect[0].startsWith("HTTP/1.0 " + STATUS_301_MOVED_PERMANENTLY + "\r\n"));
        assertTrue(redirect[0].contains("Location: /folder/\r\n"));
    }

    /**
     * Sends a request line through a fresh {@link Response}.
     *
     * @param requestLine the request line, e.g. {@code GET /index.html HTTP/1.1}
     * @return the text written through the writer (headers, and the body of error responses)
     *         and the text written through the output stream (the body of files and listings)
     */
    private String[] respond(String requestLine) throws IOException {
        StringWriter localWriter = new StringWriter();
        ByteArrayOutputStream localOutput = new ByteArrayOutputStream();
        when(request.getRequestLine()).thenReturn(requestLine);

        new Response(serverSettings, request, localOutput, localWriter).writeResponse();

        return new String[] {localWriter.toString(), localOutput.toString(StandardCharsets.UTF_8)};
    }

    /**
     * Returns the value of a header in a raw response head, or {@code null} if it is not there.
     *
     * @param headers the raw HTTP response header block
     * @param name    the header field name to look up
     * @return the header value, or {@code null} if absent
     */
    private static String headerValue(String headers, String name) {
        for (String line : headers.split("\r\n")) {
            if (line.startsWith(name + ": ")) {
                return line.substring(name.length() + 2);
            }
        }
        return null;
    }
}
