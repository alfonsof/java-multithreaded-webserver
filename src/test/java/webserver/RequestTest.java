package webserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link Request} using JUnit 5 and Mockito.
 */
class RequestTest {

    private static final int REQUEST_READ_TIMEOUT = 5000;
    private static final int HEADER_READ_TIMEOUT = 3000;

    private ServerSettings serverSettings;
    private Socket clientSocket;
    private InputStream inputStream;

    @BeforeEach
    void setUp() {
        serverSettings = mock(ServerSettings.class);
        clientSocket = mock(Socket.class);
        inputStream = new ByteArrayInputStream(new byte[0]);

        when(serverSettings.getRequestReadTimeout()).thenReturn(REQUEST_READ_TIMEOUT);
        when(serverSettings.getHeaderReadTimeout()).thenReturn(HEADER_READ_TIMEOUT);
    }

    /**
     * Helper method to build a {@link Request} backed by a raw HTTP string.
     */
    private Request createRequestWithRawData(String rawHttp) {
        BufferedReader reader = new BufferedReader(new StringReader(rawHttp));
        return new Request(serverSettings, clientSocket, inputStream, reader);
    }

    @Test
    void readRequest_ValidRequestLineAndHeaders_ReturnsTrueAndSetsTimeouts() throws IOException {
        String rawHttp = "GET /index.html HTTP/1.1\r\n"
                + "Host: localhost:8080\r\n"
                + "User-Agent: JUnit-Client\r\n"
                + "\r\n";
        Request request = createRequestWithRawData(rawHttp);

        boolean result = request.readRequest();

        assertTrue(result);
        assertEquals("GET /index.html HTTP/1.1", request.getRequestLine());
        verify(clientSocket).setSoTimeout(REQUEST_READ_TIMEOUT);
        verify(clientSocket).setSoTimeout(HEADER_READ_TIMEOUT);
    }

    @Test
    void readRequest_NullRequestLine_ReturnsFalse() throws IOException {
        // Empty stream causes reader.readLine() to return null
        Request request = createRequestWithRawData("");

        boolean result = request.readRequest();

        assertFalse(result);
        assertNull(request.getRequestLine());
        verify(clientSocket).setSoTimeout(REQUEST_READ_TIMEOUT);
    }

    @Test
    void readRequest_EmptyRequestLine_ReturnsFalse() throws IOException {
        String rawHttp = "\r\nHost: localhost\r\n\r\n";
        Request request = createRequestWithRawData(rawHttp);

        boolean result = request.readRequest();

        assertFalse(result);
        assertEquals("", request.getRequestLine());
    }

    @Test
    void readRequest_NoHeadersProvided_ReturnsFalse() throws IOException {
        // Valid request line followed immediately by an empty line (no headers)
        String rawHttp = "GET / HTTP/1.1\r\n\r\n";
        Request request = createRequestWithRawData(rawHttp);

        boolean result = request.readRequest();

        assertFalse(result);
        assertEquals("GET / HTTP/1.1", request.getRequestLine());
    }

    @Test
    void readRequest_OnlyMalformedHeaders_ReturnsFalse() throws IOException {
        // Header without ':' does not match HEADER_LINE_ACCEPTED and is skipped
        String rawHttp = "GET / HTTP/1.1\r\n"
                + "InvalidHeaderWithoutColon\r\n"
                + "\r\n";
        Request request = createRequestWithRawData(rawHttp);

        boolean result = request.readRequest();

        assertFalse(result);
    }

    @Test
    void readRequest_MixOfValidAndMalformedHeaders_ReturnsTrue() throws IOException {
        // Skips invalid header but accepts the valid one
        String rawHttp = "POST /submit HTTP/1.1\r\n"
                + "MalformedHeader\r\n"
                + "Content-Type: application/json\r\n"
                + "\r\n";
        Request request = createRequestWithRawData(rawHttp);

        boolean result = request.readRequest();

        assertTrue(result);
        assertEquals("POST /submit HTTP/1.1", request.getRequestLine());
    }

    @Test
    void readRequest_ReaderThrowsSocketTimeoutException_PropagatesException() throws IOException {
        BufferedReader mockReader = mock(BufferedReader.class);
        when(mockReader.readLine()).thenThrow(new SocketTimeoutException("Read timed out"));
        Request request = new Request(serverSettings, clientSocket, inputStream, mockReader);

        assertThrows(SocketTimeoutException.class, request::readRequest);
    }

    @Test
    void getRequestLine_BeforeReadRequest_ReturnsNull() {
        Request request = createRequestWithRawData("GET / HTTP/1.1\r\nHost: localhost\r\n\r\n");

        assertNull(request.getRequestLine());
    }
}

