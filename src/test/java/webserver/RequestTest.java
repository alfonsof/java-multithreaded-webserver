package webserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.net.SocketException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.Socket;
import java.net.SocketTimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/**
 * Unit tests for {@link Request}.
 */
class RequestTest {

    private static final int REQUEST_READ_TIMEOUT = 5000;
    private static final int HEADER_READ_TIMEOUT = 3000;

    private ServerSettings serverSettings;
    private Socket clientSocket;
    private InputStream dummyInputStream;

    @BeforeEach
    void setUp() {
        serverSettings = mock(ServerSettings.class);
        clientSocket = mock(Socket.class);
        dummyInputStream = new ByteArrayInputStream(new byte[0]);

        when(serverSettings.getRequestReadTimeout()).thenReturn(REQUEST_READ_TIMEOUT);
        when(serverSettings.getHeaderReadTimeout()).thenReturn(HEADER_READ_TIMEOUT);
    }

    private BufferedReader readerFrom(String rawHttp) {
        return new BufferedReader(new StringReader(rawHttp));
    }

    @Test
    void readRequest_validRequestWithHeaders_returnsTrueAndSetsTimeoutsInOrder() throws Exception {
        String rawRequest = ""
                + "GET /index.html HTTP/1.1\r\n"
                + "Host: localhost:9090\r\n"
                + "User-Agent: JUnit-Test\r\n"
                + "\r\n";
        Request request = new Request(serverSettings, clientSocket, dummyInputStream, readerFrom(rawRequest));

        boolean result = request.readRequest();

        assertTrue(result);
        assertEquals("GET /index.html HTTP/1.1", request.getRequestLine());

        InOrder inOrder = inOrder(clientSocket);
        inOrder.verify(clientSocket).setSoTimeout(REQUEST_READ_TIMEOUT);
        inOrder.verify(clientSocket).setSoTimeout(HEADER_READ_TIMEOUT);
    }

    @Test
    void readRequest_validRequestWithLeadingBlankLine_returnsTrue() throws Exception {
        // Verifica el comportamiento actual: la primera línea es la requestLine
        String rawRequest = ""
                + "HEAD /status HTTP/1.0\r\n"
                + "Accept: */*\r\n"
                + "\r\n";
        Request request = new Request(serverSettings, clientSocket, dummyInputStream, readerFrom(rawRequest));

        assertTrue(request.readRequest());
        assertEquals("HEAD /status HTTP/1.0", request.getRequestLine());
    }

    @Test
    void readRequest_nullRequestLine_returnsFalseAndDoesNotReadHeaders() throws Exception {
        BufferedReader emptyReader = readerFrom("");
        Request request = new Request(serverSettings, clientSocket, dummyInputStream, emptyReader);

        boolean result = request.readRequest();

        assertFalse(result);
        assertNull(request.getRequestLine());
        verify(clientSocket).setSoTimeout(REQUEST_READ_TIMEOUT);
        verify(clientSocket, never()).setSoTimeout(HEADER_READ_TIMEOUT);
    }

    @Test
    void readRequest_emptyRequestLine_returnsFalseAndDoesNotReadHeaders() throws Exception {
        String rawRequest = "\r\nHost: localhost\r\n\r\n";
        Request request = new Request(serverSettings, clientSocket, dummyInputStream, readerFrom(rawRequest));

        boolean result = request.readRequest();

        assertFalse(result);
        assertEquals("", request.getRequestLine());
        verify(clientSocket).setSoTimeout(REQUEST_READ_TIMEOUT);
        verify(clientSocket, never()).setSoTimeout(HEADER_READ_TIMEOUT);
    }

    @Test
    void readRequest_noHeadersBeforeBlankLine_returnsFalse() throws Exception {
        String rawRequest = "GET / HTTP/1.1\r\n\r\n";
        Request request = new Request(serverSettings, clientSocket, dummyInputStream, readerFrom(rawRequest));

        boolean result = request.readRequest();

        assertFalse(result);
        assertEquals("GET / HTTP/1.1", request.getRequestLine());
        verify(clientSocket).setSoTimeout(REQUEST_READ_TIMEOUT);
        verify(clientSocket).setSoTimeout(HEADER_READ_TIMEOUT);
    }

    @Test
    void readRequest_clientClosesConnectionMidHeaders_returnsFalse() throws Exception {
        // Falta la línea en blanco final (\r\n) que cierra las cabeceras
        String truncatedRequest = ""
                + "GET /index.html HTTP/1.1\r\n"
                + "Host: localhost:9090\r\n";
        Request request = new Request(serverSettings, clientSocket, dummyInputStream, readerFrom(truncatedRequest));

        boolean result = request.readRequest();

        assertFalse(result);
        assertEquals("GET /index.html HTTP/1.1", request.getRequestLine());
    }

    @Test
    void readRequest_malformedHeadersSkipped_whenAtLeastOneValidHeaderExists_returnsTrue() throws Exception {
        String rawRequest = ""
                + "GET /data HTTP/1.1\r\n"
                + "InvalidHeaderWithoutColon\r\n"
                + "Host: example.com\r\n"
                + "AnotherBadLine\r\n"
                + "\r\n";
        Request request = new Request(serverSettings, clientSocket, dummyInputStream, readerFrom(rawRequest));

        boolean result = request.readRequest();

        assertTrue(result);
        assertEquals("GET /data HTTP/1.1", request.getRequestLine());
    }

    @Test
    void readRequest_onlyMalformedHeaders_returnsFalse() throws Exception {
        String rawRequest = ""
                + "GET /data HTTP/1.1\r\n"
                + "InvalidHeaderWithoutColon\r\n"
                + "AnotherBadLine\r\n"
                + "\r\n";
        Request request = new Request(serverSettings, clientSocket, dummyInputStream, readerFrom(rawRequest));

        boolean result = request.readRequest();

        assertFalse(result);
        assertEquals("GET /data HTTP/1.1", request.getRequestLine());
    }

    @Test
    void readRequest_headerWithColonInValueAndEmptyHeaderName_matchesCurrentRegex() throws Exception {
        String rawRequest = ""
                + "GET / HTTP/1.1\r\n"
                + "Host: localhost:9090\r\n"
                + ": valueWithEmptyName\r\n"
                + "\r\n";
        Request request = new Request(serverSettings, clientSocket, dummyInputStream, readerFrom(rawRequest));

        assertTrue(request.readRequest());
    }

    @Test
    void readRequest_socketTimeoutWhileReadingRequestLine_propagatesException() throws Exception {
        BufferedReader mockReader = mock(BufferedReader.class);
        when(mockReader.readLine()).thenThrow(new SocketTimeoutException("Read timed out"));
        Request request = new Request(serverSettings, clientSocket, dummyInputStream, mockReader);

        assertThrows(SocketTimeoutException.class, request::readRequest);
        verify(clientSocket).setSoTimeout(REQUEST_READ_TIMEOUT);
        verify(clientSocket, never()).setSoTimeout(HEADER_READ_TIMEOUT);
    }

    @Test
    void readRequest_socketTimeoutWhileReadingHeaders_propagatesException() throws Exception {
        BufferedReader mockReader = mock(BufferedReader.class);
        when(mockReader.readLine())
                .thenReturn("GET / HTTP/1.1")
                .thenThrow(new SocketTimeoutException("Header read timed out"));
        Request request = new Request(serverSettings, clientSocket, dummyInputStream, mockReader);

        assertThrows(SocketTimeoutException.class, request::readRequest);
        verify(clientSocket).setSoTimeout(REQUEST_READ_TIMEOUT);
        verify(clientSocket).setSoTimeout(HEADER_READ_TIMEOUT);
    }

    @Test
    void readRequest_socketExceptionOnSocketTimeout_propagatesException() throws Exception {
        org.mockito.Mockito.doThrow(new java.net.SocketException("Socket closed"))
                .when(clientSocket).setSoTimeout(REQUEST_READ_TIMEOUT);
        Request request = new Request(serverSettings, clientSocket, dummyInputStream,
                readerFrom("GET / HTTP/1.1\r\n\r\n"));

        assertThrows(SocketException.class, request::readRequest);
    }

    @Test
    void getRequestLine_beforeReadRequest_returnsNull() {
        Request request = new Request(serverSettings, clientSocket, dummyInputStream, readerFrom(""));

        assertNull(request.getRequestLine());
    }
}