package webserver;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Writer;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

/**
 * Unit tests for {@link HttpHandler} using JUnit 5 and Mockito.
 */
class HttpHandlerTest {

    private ServerSettings serverSettings;
    private Socket clientSocket;
    private InputStream inputStream;
    private OutputStream outputStream;
    private HttpHandler httpHandler;

    @BeforeEach
    void setUp() throws IOException {
        serverSettings = mock(ServerSettings.class);
        clientSocket = mock(Socket.class);

        // Simulate empty input stream and capture output stream
        inputStream = new ByteArrayInputStream("GET / HTTP/1.1\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        outputStream = new ByteArrayOutputStream();

        when(clientSocket.getInputStream()).thenReturn(inputStream);
        when(clientSocket.getOutputStream()).thenReturn(outputStream);

        httpHandler = new HttpHandler(serverSettings, clientSocket);
    }

    @Test
    void handleConnection_ValidRequest_WritesResponse() throws IOException {
        // Intercept Request and Response instantiation
        try (MockedConstruction<Request> mockedRequest = mockConstruction(Request.class,
                (mock, context) -> when(mock.readRequest()).thenReturn(true));
             MockedConstruction<Response> mockedResponse = mockConstruction(Response.class)) {

            // Execute the method under test
            httpHandler.handleConnection();

            // Verify that the valid response path was triggered
            Response responseMock = mockedResponse.constructed().get(0);
            verify(responseMock).writeResponse();
            verify(responseMock, never()).writeBadRequestResponse(any(Writer.class));
            verify(clientSocket).close();
        }
    }

    @Test
    void handleConnection_InvalidRequest_WritesBadRequestResponse() throws IOException {
        // Simulate readRequest() returning false (malformed HTTP request)
        try (MockedConstruction<Request> mockedRequest = mockConstruction(Request.class,
                (mock, context) -> when(mock.readRequest()).thenReturn(false));
             MockedConstruction<Response> mockedResponse = mockConstruction(Response.class)) {

            // Execute the method under test
            httpHandler.handleConnection();

            // Verify that a 400 Bad Request response was written
            Response responseMock = mockedResponse.constructed().get(0);
            verify(responseMock).writeBadRequestResponse(any(Writer.class));
            verify(responseMock, never()).writeResponse();
            verify(clientSocket).close();
        }
    }

    @Test
    void handleConnection_SocketTimeoutException_WritesRequestTimeoutResponse() throws IOException {
        // Simulate SocketTimeoutException when reading the request
        try (MockedConstruction<Request> mockedRequest = mockConstruction(Request.class,
                (mock, context) -> when(mock.readRequest()).thenThrow(new SocketTimeoutException("Read timed out")));
             MockedConstruction<Response> mockedResponse = mockConstruction(Response.class)) {

            // Execute the method under test
            httpHandler.handleConnection();

            // Verify that a 408 Request Timeout response was written
            Response responseMock = mockedResponse.constructed().get(0);
            verify(responseMock).writeRequestTimeoutResponse(any(Writer.class));
            verify(responseMock, never()).writeResponse();
            verify(clientSocket).close();
        }
    }

    @Test
    void handleConnection_SocketException_WritesServerErrorResponse() throws IOException {
        // Simulate SocketException during request reading
        try (MockedConstruction<Request> mockedRequest = mockConstruction(Request.class,
                (mock, context) -> when(mock.readRequest()).thenThrow(new SocketException("Connection reset")));
             MockedConstruction<Response> mockedResponse = mockConstruction(Response.class)) {

            // Execute the method under test
            httpHandler.handleConnection();

            // Verify that a 500 Server Error response was written
            Response responseMock = mockedResponse.constructed().get(0);
            verify(responseMock).writeServerErrorResponse(any(Writer.class));
            verify(responseMock, never()).writeResponse();
            verify(clientSocket).close();
        }
    }

    @Test
    void handleConnection_GeneralIOException_PropagatesException() throws IOException {
        // Simulate a general IOException that is not caught by the try-catch block
        try (MockedConstruction<Request> mockedRequest = mockConstruction(Request.class,
                (mock, context) -> doThrow(new IOException("Stream closed")).when(mock).readRequest());
             MockedConstruction<Response> mockedResponse = mockConstruction(Response.class)) {

            // Verify that the IOException bubbles up to the caller, and that the connection is closed anyway
            assertThrows(IOException.class, () -> httpHandler.handleConnection());
            verify(clientSocket).close();
        }
    }

    @Test
    void handleConnection_UnexpectedRuntimeException_ClosesSocketAndPropagatesException() throws IOException {
        // Simulate an unchecked exception while reading the request
        try (MockedConstruction<Request> mockedRequest = mockConstruction(Request.class,
                (mock, context) -> when(mock.readRequest()).thenThrow(new IllegalStateException("Simulated failure")));
             MockedConstruction<Response> mockedResponse = mockConstruction(Response.class)) {

            // The exception bubbles up, but the connection must not be left open
            assertThrows(IllegalStateException.class, () -> httpHandler.handleConnection());
            verify(clientSocket).close();
        }
    }

    @Test
    void handleConnection_WritingTheResponseFails_ClosesSocketAndPropagatesException() throws IOException {
        // Simulate an I/O error while the response is being written (for example, the client went away)
        try (MockedConstruction<Request> mockedRequest = mockConstruction(Request.class,
                (mock, context) -> when(mock.readRequest()).thenReturn(true));
             MockedConstruction<Response> mockedResponse = mockConstruction(Response.class,
                (mock, context) -> doThrow(new IOException("Simulated write error")).when(mock).writeResponse())) {

            // The exception bubbles up, but the connection must not be left open
            assertThrows(IOException.class, () -> httpHandler.handleConnection());
            verify(clientSocket).close();
        }
    }

    @Test
    void handleConnection_OutputStreamCannotBeOpened_ClosesSocketAndPropagatesException() throws IOException {
        // Simulate a socket that fails when its output stream is requested
        when(clientSocket.getOutputStream()).thenThrow(new IOException("Simulated socket error"));

        assertThrows(IOException.class, () -> httpHandler.handleConnection());
        verify(clientSocket).close();
    }
}

