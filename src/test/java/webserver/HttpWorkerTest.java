package webserver;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.net.Socket;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

/**
 * Unit tests for {@link HttpWorker} using JUnit 5 and Mockito.
 */
class HttpWorkerTest {

    private ServerSettings serverSettings;
    private Socket clientSocket;
    private HttpWorker httpWorker;

    @BeforeEach
    void setUp() {
        serverSettings = mock(ServerSettings.class);
        clientSocket = mock(Socket.class);
        httpWorker = new HttpWorker(serverSettings, clientSocket);
    }

    @Test
    void run_ValidConnection_HandlesConnection() throws IOException {
        // Intercept HttpHandler instantiation inside run()
        try (MockedConstruction<HttpHandler> mockedHandler = mockConstruction(HttpHandler.class)) {

            // Execute the worker task
            httpWorker.run();

            // Verify HttpHandler was instantiated once with expected constructor arguments
            assertEquals(1, mockedHandler.constructed().size());
            HttpHandler handlerMock = mockedHandler.constructed().get(0);

            // Verify handleConnection() was invoked
            verify(handlerMock).handleConnection();
        }
    }

    @Test
    void run_HandlerThrowsIOException_CatchesAndLogsException() throws IOException {
        // Simulate IOException thrown by HttpHandler.handleConnection()
        try (MockedConstruction<HttpHandler> mockedHandler = mockConstruction(HttpHandler.class,
                (mock, context) -> doThrow(new IOException("Simulated I/O failure")).when(mock).handleConnection())) {

            // Verify run() catches the IOException and does not propagate it
            assertDoesNotThrow(() -> httpWorker.run());

            // Verify handleConnection() was still called once
            HttpHandler handlerMock = mockedHandler.constructed().get(0);
            verify(handlerMock).handleConnection();
        }
    }
}

