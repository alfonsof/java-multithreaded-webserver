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
 * Unit tests for {@link Response}.
 */
class ResponseTest {

    @TempDir
    Path tempDir;

    private ServerSettings serverSettings;
    private Request request;
    private ByteArrayOutputStream output;
    private StringWriter writer;

    @BeforeEach
    void setUp() {
        serverSettings = mock(ServerSettings.class);
        request = mock(Request.class);
        output = new ByteArrayOutputStream();
        writer = new StringWriter();

        when(serverSettings.getDocumentRoot()).thenReturn(tempDir.toAbsolutePath().toString());
        when(serverSettings.getFileBufferSize()).thenReturn(4096);
        when(serverSettings.getDirectoryListing()).thenReturn(false);
    }

    @Test
    void writeResponse_validGetFile_writes200HeadersAndBody() throws Exception {
        Files.writeString(tempDir.resolve("hello.html"), "<h1>Hello</h1>", StandardCharsets.UTF_8);
        when(request.getRequestLine()).thenReturn("GET /hello.html HTTP/1.1");

        Response response = new Response(serverSettings, request, output, writer);
        response.writeResponse();

        String headersAndText = writer.toString();
        assertTrue(headersAndText.startsWith("HTTP/1.1 200 OK\r\n"));
        assertTrue(headersAndText.contains("Content-Type: text/html\r\n"));
        assertTrue(headersAndText.contains("Content-Length: 14\r\n"));
        assertEquals("<h1>Hello</h1>", output.toString(StandardCharsets.UTF_8));
    }

    @Test
    void writeResponse_validHeadFile_writesHeadersOnlyWithoutBody() throws Exception {
        Files.writeString(tempDir.resolve("style.css"), "body { margin: 0; }", StandardCharsets.UTF_8);
        when(request.getRequestLine()).thenReturn("HEAD /style.css HTTP/1.0");

        Response response = new Response(serverSettings, request, output, writer);
        response.writeResponse();

        String headersAndText = writer.toString();
        assertTrue(headersAndText.startsWith("HTTP/1.0 200 OK\r\n"));
        assertTrue(headersAndText.contains("Content-Type: text/css\r\n"));
        assertEquals(0, output.size());
    }

    @Test
    void writeResponse_directoryWithoutTrailingSlash_writes301WithLocationAndQuery() throws Exception {
        Files.createDirectory(tempDir.resolve("docs"));
        when(request.getRequestLine()).thenReturn("GET /docs?page=2 HTTP/1.1");

        Response response = new Response(serverSettings, request, output, writer);
        response.writeResponse();

        String headersAndText = writer.toString();
        assertTrue(headersAndText.startsWith("HTTP/1.1 301 Moved Permanently\r\n"));
        assertTrue(headersAndText.contains("Location: /docs/?page=2\r\n"));
        assertTrue(headersAndText.contains("Content-Length: 0\r\n"));
        assertEquals(0, output.size());
    }

    @Test
    void writeResponse_directoryWithIndexHtml_servesIndexFile() throws Exception {
        Path subdir = Files.createDirectory(tempDir.resolve("app"));
        Files.writeString(subdir.resolve("index.html"), "<p>Index</p>", StandardCharsets.UTF_8);
        when(request.getRequestLine()).thenReturn("GET /app/ HTTP/1.1");

        Response response = new Response(serverSettings, request, output, writer);
        response.writeResponse();

        assertTrue(writer.toString().startsWith("HTTP/1.1 200 OK\r\n"));
        assertEquals("<p>Index</p>", output.toString(StandardCharsets.UTF_8));
    }

    @Test
    void writeResponse_directoryListingEnabled_writesHtmlListingForGetAndOmitsBodyForHead() throws Exception {
        when(serverSettings.getDirectoryListing()).thenReturn(true);
        Path dir = Files.createDirectory(tempDir.resolve("files"));
        Files.writeString(dir.resolve("readme.txt"), "abc", StandardCharsets.UTF_8);
        when(request.getRequestLine()).thenReturn("GET /files/ HTTP/1.1");

        Response getResponse = new Response(serverSettings, request, output, writer);
        getResponse.writeResponse();

        assertTrue(writer.toString().startsWith("HTTP/1.1 200 OK\r\n"));
        assertTrue(writer.toString().contains("Content-Type: text/html; charset=UTF-8\r\n"));
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("readme.txt"));

        ByteArrayOutputStream headOutput = new ByteArrayOutputStream();
        StringWriter headWriter = new StringWriter();
        when(request.getRequestLine()).thenReturn("HEAD /files/ HTTP/1.1");

        Response headResponse = new Response(serverSettings, request, headOutput, headWriter);
        headResponse.writeResponse();

        assertTrue(headWriter.toString().startsWith("HTTP/1.1 200 OK\r\n"));
        assertEquals(0, headOutput.size());
    }

    @Test
    void writeResponse_directoryListingDisabledWithoutIndex_writes404() throws Exception {
        Files.createDirectory(tempDir.resolve("private_dir"));
        when(request.getRequestLine()).thenReturn("GET /private_dir/ HTTP/1.1");

        Response response = new Response(serverSettings, request, output, writer);
        response.writeResponse();

        String out = writer.toString();
        assertTrue(out.startsWith("HTTP/1.1 404 Not Found\r\n"));
        assertTrue(out.contains("<html><title>404 Not Found</title><body><h1>404 Not Found</h1></body></html>"));
    }

    @Test
    void writeResponse_pathTraversalOutsideDocumentRoot_writes403() throws Exception {
        when(request.getRequestLine()).thenReturn("GET /../../etc/passwd HTTP/1.1");

        Response response = new Response(serverSettings, request, output, writer);
        response.writeResponse();

        String out = writer.toString();
        assertTrue(out.startsWith("HTTP/1.1 403 Forbidden\r\n"));
        assertTrue(out.contains("<html><title>403 Forbidden</title><body><h1>403 Forbidden</h1></body></html>"));
    }

    @Test
    void writeResponse_nullByteInPath_writes400() throws Exception {
        when(request.getRequestLine()).thenReturn("GET /test%00.html HTTP/1.1");

        Response response = new Response(serverSettings, request, output, writer);
        response.writeResponse();

        String out = writer.toString();
        assertTrue(out.startsWith("HTTP/1.1 400 Bad Request\r\n"));
        assertTrue(out.contains("<html><title>400 Bad Request</title><body><h1>400 Bad Request</h1></body></html>"));
    }

    @Test
    void writeResponse_hiddenFile_writes404() throws Exception {
        Files.writeString(tempDir.resolve(".secret"), "top-secret", StandardCharsets.UTF_8);
        when(request.getRequestLine()).thenReturn("GET /.secret HTTP/1.1");

        Response response = new Response(serverSettings, request, output, writer);
        response.writeResponse();

        assertTrue(writer.toString().startsWith("HTTP/1.1 404 Not Found\r\n"));
    }

    @Test
    void writeResponse_unsupportedHttpVersionOrMethod_writes501() throws Exception {
        when(request.getRequestLine()).thenReturn("GET / HTTP/2.0");

        Response response = new Response(serverSettings, request, output, writer);
        response.writeResponse();

        assertTrue(writer.toString().startsWith("HTTP/2.0 501 Not Implemented\r\n"));

        StringWriter postWriter = new StringWriter();
        when(request.getRequestLine()).thenReturn("POST / HTTP/1.1");

        Response postResponse = new Response(serverSettings, request, new ByteArrayOutputStream(), postWriter);
        postResponse.writeResponse();

        assertTrue(postWriter.toString().startsWith("HTTP/1.1 501 Not Implemented\r\n"));
    }

    @Test
    void writeErrorResponse_writesExpectedStatusBodyAndOmitsBodyForHeadRequest() throws Exception {
        when(request.getRequestLine()).thenReturn("GET /missing HTTP/1.1");
        Response response = new Response(serverSettings, request, output, writer);

        response.writeErrorResponse(writer, Response.DEFAULT_HTTP_VERSION, 400);
        String badRequestOut = writer.toString();
        assertTrue(badRequestOut.startsWith("HTTP/1.1 400 Bad Request\r\n"));
        assertTrue(badRequestOut.contains("<html><title>400 Bad Request</title><body><h1>400 Bad Request</h1></body></html>"));

        StringWriter timeoutWriter = new StringWriter();
        response.writeErrorResponse(timeoutWriter, Response.DEFAULT_HTTP_VERSION, 408);
        assertTrue(timeoutWriter.toString().startsWith("HTTP/1.1 408 Request Timeout\r\n"));

        StringWriter errorWriter = new StringWriter();
        response.writeErrorResponse(errorWriter, Response.DEFAULT_HTTP_VERSION, 500);
        assertTrue(errorWriter.toString().startsWith("HTTP/1.1 500 Internal Server Error\r\n"));

        // Si la petición previa fue HEAD, el cuerpo de error no debe incluirse
        when(request.getRequestLine()).thenReturn("HEAD /missing HTTP/1.1");
        Response headResponse = new Response(serverSettings, request, new ByteArrayOutputStream(), new StringWriter());
        headResponse.writeResponse(); // genera 404 sin cuerpo

        StringWriter head404Writer = new StringWriter();
        headResponse.writeErrorResponse(head404Writer, "1.1", 404);
        String head404Out = head404Writer.toString();
        assertTrue(head404Out.startsWith("HTTP/1.1 404 Not Found\r\n"));
        assertFalse(head404Out.contains("<html>"));
    }

    @Test
    void writeErrorResponse_blankHttpVersion_fallsBackToDefaultHttpVersion() throws IOException {
        when(request.getRequestLine()).thenReturn("GET / HTTP/1.1");
        Response response = new Response(serverSettings, request, output, writer);

        response.writeErrorResponse(writer, "", 500);

        assertTrue(writer.toString().startsWith("HTTP/1.1 500 Internal Server Error\r\n"));
    }
}