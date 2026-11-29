package webserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;

/**
 * Unit tests for {@link RunThreadPooledWebServer} using JUnit 5 and Mockito.
 */
class RunThreadPooledWebServerTest {

    @TempDir
    Path tempDir;

    @Test
    void startServer_ValidDocumentRoot_StartsServerAndReturnsZero() {
        String validDocRoot = tempDir.toString();

        // Intercept ServerSettings and ThreadPooledWebServer instantiation
        try (MockedConstruction<ServerSettings> mockedSettings = mockConstruction(ServerSettings.class,
                (mock, context) -> when(mock.getDocumentRoot()).thenReturn(validDocRoot));
             MockedConstruction<ThreadPooledWebServer> mockedServer = mockConstruction(ThreadPooledWebServer.class)) {

            // Execute server startup logic
            int exitCode = RunThreadPooledWebServer.startServer(new String[] {});

            // Verify exit code, settings initialization, and server execution
            assertEquals(0, exitCode);
            assertEquals(1, mockedSettings.constructed().size());
            assertEquals(1, mockedServer.constructed().size());
            ThreadPooledWebServer serverMock = mockedServer.constructed().get(0);
            verify(serverMock).run();
        }
    }

    @Test
    void startServer_NonExistentDocumentRoot_ReturnsErrorCodeWithoutStartingServer() {
        String invalidDocRoot = tempDir.resolve("non-existent-folder").toString();

        // Intercept ServerSettings and ThreadPooledWebServer instantiation
        try (MockedConstruction<ServerSettings> mockedSettings = mockConstruction(ServerSettings.class,
                (mock, context) -> when(mock.getDocumentRoot()).thenReturn(invalidDocRoot));
             MockedConstruction<ThreadPooledWebServer> mockedServer = mockConstruction(ThreadPooledWebServer.class)) {

            // Execute server startup logic
            int exitCode = RunThreadPooledWebServer.startServer(new String[] {});

            // Verify error code -1 and ensure ThreadPooledWebServer was never instantiated
            assertEquals(-1, exitCode);
            assertEquals(0, mockedServer.constructed().size());
        }
    }

    @Test
    void constructor_InvokedViaReflection_ThrowsIllegalAccessError() throws NoSuchMethodException {
        Constructor<RunThreadPooledWebServer> constructor = RunThreadPooledWebServer.class.getDeclaredConstructor();
        constructor.setAccessible(true);

        InvocationTargetException thrown = assertThrows(InvocationTargetException.class, constructor::newInstance);
        assertInstanceOf(IllegalAccessError.class, thrown.getCause());
        assertEquals("Utility class", thrown.getCause().getMessage());
    }
}
