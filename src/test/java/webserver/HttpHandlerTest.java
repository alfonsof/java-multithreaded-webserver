package webserver;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.Writer;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

/**
 * Unit tests for {@link HttpHandler}.
 */
class HttpHandlerTest {

    private ServerSettings serverSettings;
    private Socket clientSocket;
    private ByteArrayOutputStream socketOutput;

    @BeforeEach
    void setUp() throws Exception {
        serverSettings = mock(ServerSettings.class);
        clientSocket = mock(Socket.class);
        byte[] dummyRequestBytes = "GET / HTTP/1.1\r\nHost: localhost\r\n\r\n".getBytes(StandardCharsets.UTF_8);
        socketOutput = new ByteArrayOutputStream();

        when(clientSocket.getInputStream()).thenReturn(new ByteArrayInputStream(dummyRequestBytes));
        when(clientSocket.getOutputStream()).thenReturn(socketOutput);
    }

    @Test
    void handleConnection_validRequest_writesResponseAndClosesSocket() throws Exception {
        try (MockedConstruction<Request> ignoredRequestMock = mockConstruction(
                Request.class,
                (mock, context) -> when(mock.readRequest()).thenReturn(true));
             MockedConstruction<Response> responseMock = mockConstruction(Response.class)) {

            HttpHandler handler = new HttpHandler(serverSettings, clientSocket);
            handler.handleConnection();

            Response constructedResponse = responseMock.constructed().get(0);
            verify(constructedResponse).writeResponse();
            verify(constructedResponse, never()).writeErrorResponse(any(), any(), eq(400));
            verify(clientSocket).close();
        }
    }

    @Test
    void handleConnection_invalidRequest_writes400BadRequest() throws Exception {
        try (MockedConstruction<Request> ignoredRequestMock = mockConstruction(
                Request.class,
                (mock, context) -> when(mock.readRequest()).thenReturn(false));
             MockedConstruction<Response> responseMock = mockConstruction(Response.class)) {

            HttpHandler handler = new HttpHandler(serverSettings, clientSocket);
            handler.handleConnection();

            Response constructedResponse = responseMock.constructed().get(0);
            verify(constructedResponse).writeErrorResponse(
                    any(Writer.class),
                    eq(Response.DEFAULT_HTTP_VERSION),
                    eq(400));
            verify(constructedResponse, never()).writeResponse();
            verify(clientSocket).close();
        }
    }

    @Test
    void handleConnection_socketTimeoutException_writes408RequestTimeout() throws Exception {
        try (MockedConstruction<Request> ignoredRequestMock = mockConstruction(
                Request.class,
                (mock, context) -> when(mock.readRequest()).thenThrow(new SocketTimeoutException("Timeout")));
             MockedConstruction<Response> responseMock = mockConstruction(Response.class)) {

            HttpHandler handler = new HttpHandler(serverSettings, clientSocket);
            handler.handleConnection();

            Response constructedResponse = responseMock.constructed().get(0);
            verify(constructedResponse).writeErrorResponse(
                    any(Writer.class),
                    eq(Response.DEFAULT_HTTP_VERSION),
                    eq(408));
            verify(clientSocket).close();
        }
    }

    @Test
    void handleConnection_socketException_writes500InternalServerError() throws Exception {
        try (MockedConstruction<Request> ignoredRequestMock = mockConstruction(
                Request.class,
                (mock, context) -> when(mock.readRequest()).thenThrow(new SocketException("Connection reset")));
             MockedConstruction<Response> responseMock = mockConstruction(Response.class)) {

            HttpHandler handler = new HttpHandler(serverSettings, clientSocket);
            handler.handleConnection();

            Response constructedResponse = responseMock.constructed().get(0);
            verify(constructedResponse).writeErrorResponse(
                    any(Writer.class),
                    eq(Response.DEFAULT_HTTP_VERSION),
                    eq(500));
            verify(clientSocket).close();
        }
    }

    @Test
    void handleConnection_ioExceptionNotSocketException_propagatesAndClosesSocket() throws Exception {
        try (MockedConstruction<Request> ignoredRequestMock = mockConstruction(
                Request.class,
                (mock, context) -> when(mock.readRequest()).thenThrow(new IOException("I/O error")));
             MockedConstruction<Response> responseMock = mockConstruction(Response.class)) {

            HttpHandler handler = new HttpHandler(serverSettings, clientSocket);

            assertThrows(IOException.class, handler::handleConnection);
            Response constructedResponse = responseMock.constructed().get(0);
            verify(constructedResponse, never()).writeErrorResponse(any(), any(), any(Integer.class));
            verify(clientSocket).close();
        }
    }

    @Test
    void handleConnection_getInputStreamFails_propagatesIOExceptionAndClosesSocket() throws Exception {
        when(clientSocket.getInputStream()).thenThrow(new IOException("Stream failure"));

        HttpHandler handler = new HttpHandler(serverSettings, clientSocket);

        assertThrows(IOException.class, handler::handleConnection);
        verify(clientSocket).close();
    }

    @Test
    void handleConnection_socketCloseThrowsIOException_stillCompletesTryWithResources() throws Exception {
        doThrow(new IOException("Close failed")).when(clientSocket).close();

        try (MockedConstruction<Request> ignoredRequestMock = mockConstruction(
                Request.class,
                (mock, context) -> when(mock.readRequest()).thenReturn(true));
             MockedConstruction<Response> responseMock = mockConstruction(Response.class)) {

            HttpHandler handler = new HttpHandler(serverSettings, clientSocket);

            assertThrows(IOException.class, handler::handleConnection);
            Response constructedResponse = responseMock.constructed().get(0);
            verify(constructedResponse).writeResponse();
            assertTrue(socketOutput != null);
        }
    }
}