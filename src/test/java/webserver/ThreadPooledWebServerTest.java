package webserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

/**
 * Unit tests for {@link ThreadPooledWebServer} using JUnit 5 and Mockito.
 */
class ThreadPooledWebServerTest {

    private static final int TEST_PORT = 8080;
    private static final int TEST_THREADS = 4;

    private ServerSettings serverSettings;
    private ExecutorService executorService;

    @BeforeEach
    void setUp() {
        serverSettings = mock(ServerSettings.class);
        executorService = mock(ExecutorService.class);

        when(serverSettings.getServerPort()).thenReturn(TEST_PORT);
        when(serverSettings.getNThreads()).thenReturn(TEST_THREADS);
    }

    @Test
    void run_AcceptsClientThenStopped_DispatchesWorkerAndExitsCleanly() throws IOException {
        Socket clientSocket = mock(Socket.class);
        AtomicReference<ThreadPooledWebServer> serverRef = new AtomicReference<>();

        try (MockedStatic<Executors> mockedExecutors = mockStatic(Executors.class);
             MockedConstruction<HttpWorker> mockedWorkers = mockConstruction(HttpWorker.class);
             MockedConstruction<ServerSocket> mockedServerSockets = mockConstruction(ServerSocket.class,
                     (mock, context) -> {
                         // First accept() returns a client socket; second accept() simulates stop() being called
                         when(mock.accept())
                                 .thenReturn(clientSocket)
                                 .thenAnswer(invocation -> {
                                     serverRef.get().stop();
                                     throw new IOException("Socket closed");
                                 });
                     })) {

            mockedExecutors.when(() -> Executors.newFixedThreadPool(TEST_THREADS)).thenReturn(executorService);
            ThreadPooledWebServer webServer = new ThreadPooledWebServer(serverSettings);
            serverRef.set(webServer);

            // Run server loop
            webServer.run();

            // Verify ServerSocket was opened on configured port and closed on stop()
            assertEquals(1, mockedServerSockets.constructed().size());
            ServerSocket serverSocketMock = mockedServerSockets.constructed().get(0);
            verify(serverSocketMock).close();

            // Verify HttpWorker was created and submitted to the thread pool
            assertEquals(1, mockedWorkers.constructed().size());
            verify(executorService).execute(mockedWorkers.constructed().get(0));
        }
    }

    @Test
    void run_CannotOpenServerSocket_ThrowsWebServerException() throws IOException {
        // Bind a real ServerSocket to a free ephemeral port so the port is guaranteed to be in use
        try (ServerSocket occupiedSocket = new ServerSocket(0);
             MockedStatic<Executors> mockedExecutors = mockStatic(Executors.class)) {

            int occupiedPort = occupiedSocket.getLocalPort();
            when(serverSettings.getServerPort()).thenReturn(occupiedPort);
            mockedExecutors.when(() -> Executors.newFixedThreadPool(TEST_THREADS)).thenReturn(executorService);

            ThreadPooledWebServer webServer = new ThreadPooledWebServer(serverSettings);

            WebServerException exception = assertThrows(WebServerException.class, webServer::run);
            assertEquals("Cannot open port: " + occupiedPort, exception.getMessage());
            verify(executorService, never()).execute(any());
        }
    }

    @Test
    void run_AcceptThrowsIOExceptionWhileRunning_ThrowsWebServerException() throws IOException {
        try (MockedStatic<Executors> mockedExecutors = mockStatic(Executors.class);
             MockedConstruction<ServerSocket> mockedServerSockets = mockConstruction(ServerSocket.class,
                     (mock, context) -> {
                         when(mock.accept()).thenThrow(new IOException("Unexpected accept error"));
                     })) {

            mockedExecutors.when(() -> Executors.newFixedThreadPool(TEST_THREADS)).thenReturn(executorService);
            ThreadPooledWebServer webServer = new ThreadPooledWebServer(serverSettings);

            WebServerException exception = assertThrows(WebServerException.class, webServer::run);
            assertEquals("Error accepting client connection", exception.getMessage());
            verify(executorService, never()).execute(any());
        }
    }

    @Test
    void stop_ServerSocketCloseThrowsIOException_ThrowsWebServerException() throws IOException {
        AtomicReference<ThreadPooledWebServer> serverRef = new AtomicReference<>();

        try (MockedStatic<Executors> mockedExecutors = mockStatic(Executors.class);
             MockedConstruction<ServerSocket> mockedServerSockets = mockConstruction(ServerSocket.class,
                     (mock, context) -> {
                         doThrow(new IOException("Close failure")).when(mock).close();
                         when(mock.accept()).thenAnswer(invocation -> {
                             serverRef.get().stop();
                             return null;
                         });
                     })) {

            mockedExecutors.when(() -> Executors.newFixedThreadPool(TEST_THREADS)).thenReturn(executorService);
            ThreadPooledWebServer webServer = new ThreadPooledWebServer(serverSettings);
            serverRef.set(webServer);

            WebServerException exception = assertThrows(WebServerException.class, webServer::run);
            assertEquals("Error closing Web Server", exception.getMessage());
        }
    }
}
