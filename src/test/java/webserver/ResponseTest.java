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

        assertTrue(headers.startsWith("HTTP/1.1 " + ServerSettings.HTTP_STR_OK + "\r\n"));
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

        assertTrue(headers.startsWith("HTTP/1.0 " + ServerSettings.HTTP_STR_OK + "\r\n"));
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

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + ServerSettings.HTTP_STR_OK + "\r\n"));
        assertTrue(output.contains("Content-Type: text/html\r\n"));
        assertTrue(output.contains("<title>Index of /docs/</title>"));
        assertTrue(output.contains("<h1>Index of /docs/</h1>"));
        assertTrue(output.contains("<th>Name</th><th>Last modified</th><th>Size</th>"));
        assertTrue(output.contains("<a href=\"../\">../</a>"));
        assertTrue(output.contains("<a href=\"nestedFolder/\">nestedFolder/</a>"));
        assertTrue(output.contains("<a href=\"guide.pdf\">guide.pdf</a>"));
    }

    @Test
    void writeResponse_DirectoryListingDisabled_Writes404NotFound() throws IOException {
        when(serverSettings.getDirectoryListing()).thenReturn(false);
        Files.createDirectory(tempDocRoot.resolve("privateDir"));
        when(request.getRequestLine()).thenReturn("GET /privateDir/ HTTP/1.1");

        response.writeResponse();

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + ServerSettings.HTTP_STR_NOT_FOUND + "\r\n"));
    }

    @Test
    void writeResponse_FileDoesNotExist_Writes404NotFound() throws IOException {
        when(request.getRequestLine()).thenReturn("GET /missing.html HTTP/1.1");

        response.writeResponse();

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + ServerSettings.HTTP_STR_NOT_FOUND + "\r\n"));
        assertTrue(output.contains("<h1>" + ServerSettings.HTTP_STR_NOT_FOUND + "</h1>"));
    }

    @Test
    void writeResponse_ParentPathDoesNotExist_Writes400BadRequest() throws IOException {
        when(request.getRequestLine()).thenReturn("GET /nonexistent-folder/file.html HTTP/1.1");

        response.writeResponse();

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + ServerSettings.HTTP_STR_BAD_REQUEST + "\r\n"));
    }

    @Test
    void writeResponse_UnsupportedHttpVersion_Writes501NotImplemented() throws IOException {
        when(request.getRequestLine()).thenReturn("GET /index.html HTTP/2.0");

        response.writeResponse();

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/2.0 " + ServerSettings.HTTP_STR_NOT_IMPLEMENTED + "\r\n"));
        assertTrue(output.contains("(http version 2.0)"));
    }

    @Test
    void writeResponse_UnsupportedHttpMethod_Writes501NotImplemented() throws IOException {
        when(request.getRequestLine()).thenReturn("POST /index.html HTTP/1.1");

        response.writeResponse();

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + ServerSettings.HTTP_STR_NOT_IMPLEMENTED + "\r\n"));
    }

    @Test
    void writeResponse_UnknownFileExtension_OmitsContentTypeValue() throws IOException {
        Files.writeString(tempDocRoot.resolve("data.bin"), "binarydata", StandardCharsets.UTF_8);
        when(request.getRequestLine()).thenReturn("GET /data.bin HTTP/1.1");

        response.writeResponse();

        String headers = writer.toString();
        assertTrue(headers.startsWith("HTTP/1.1 " + ServerSettings.HTTP_STR_OK + "\r\n"));
        assertTrue(headers.contains("Content-Type: \r\n"));
    }

    @Test
    void writeResponse_PathTraversalAttempt_StripsDoubleDotsSafely() throws IOException {
        Files.writeString(tempDocRoot.resolve("safe.txt"), "safe content", StandardCharsets.UTF_8);
        when(request.getRequestLine()).thenReturn("GET /../../safe.txt HTTP/1.1");

        response.writeResponse();

        String headers = writer.toString();
        String body = outputStream.toString(StandardCharsets.UTF_8);
        assertTrue(headers.startsWith("HTTP/1.1 " + ServerSettings.HTTP_STR_OK + "\r\n"));
        assertEquals("safe content", body);
    }

    @Test
    void writeBadRequestResponse_Writes400BadRequest() throws IOException {
        response.writeBadRequestResponse(writer);

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + ServerSettings.HTTP_STR_BAD_REQUEST + "\r\n"));
        assertTrue(output.contains("Content-Type: text/html\r\n"));
        assertTrue(output.contains("Connection: close\r\n"));
        assertTrue(output.contains("Content-Length: "));
        assertTrue(output.contains("\r\n\r\n<html>"));
        assertTrue(output.contains("<h1>" + ServerSettings.HTTP_STR_BAD_REQUEST + "</h1>"));
    }

    @Test
    void writeRequestTimeoutResponse_Writes408RequestTimeout() throws IOException {
        response.writeRequestTimeoutResponse(writer);

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + ServerSettings.HTTP_STR_REQUEST_TIMEOUT + "\r\n"));
        assertTrue(output.contains("Content-Type: text/html\r\n"));
        assertTrue(output.contains("Connection: close\r\n"));
        assertTrue(output.contains("Content-Length: "));
        assertTrue(output.contains("\r\n\r\n<html>"));
        assertTrue(output.contains("<h1>" + ServerSettings.HTTP_STR_REQUEST_TIMEOUT + "</h1>"));
    }

    @Test
    void writeServerErrortResponse_Writes500ServerError() throws IOException {
        response.writeServerErrortResponse(writer);

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 " + ServerSettings.HTTP_STR_SERVER_ERROR + "\r\n"));
        assertTrue(output.contains("Content-Type: text/html\r\n"));
        assertTrue(output.contains("Connection: close\r\n"));
        assertTrue(output.contains("Content-Length: "));
        assertTrue(output.contains("\r\n\r\n<html>"));
        assertTrue(output.contains("<h1>" + ServerSettings.HTTP_STR_SERVER_ERROR + "</h1>"));
    }

    @Test
    void writeResponse_DirectoryWithoutTrailingSlash_Writes301MovedPermanentlyWithLocation() throws IOException {
        Files.createDirectory(tempDocRoot.resolve("test-files"));
        when(request.getRequestLine()).thenReturn("GET /test-files HTTP/1.1");

        response.writeResponse();

        String output = writer.toString();
        assertTrue(output.startsWith("HTTP/1.1 301 Moved Permanently\r\n"));
        assertTrue(output.contains("Location: /test-files/\r\n"));
        assertTrue(output.contains("Connection: close\r\n"));
        assertTrue(output.contains("Content-Length: 0\r\n"));
        assertTrue(output.endsWith("\r\n\r\n"));
        assertEquals("", outputStream.toString(StandardCharsets.UTF_8));
    }
}
