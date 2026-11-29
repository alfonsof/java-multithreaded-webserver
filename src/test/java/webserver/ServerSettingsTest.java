package webserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

/**
 * Unit tests for {@link ServerSettings} using JUnit 5 and Mockito.
 */
class ServerSettingsTest {

    @Test
    void constructor_ReadConfigFalse_UsesDefaultSettings() {
        ServerSettings settings = new ServerSettings(false);

        assertEquals(ServerSettings.SERVER_PORT_DEFAULT, settings.getServerPort());
        assertEquals(ServerSettings.DOCUMENT_ROOT_DEFAULT, settings.getDocumentRoot());
        assertEquals(ServerSettings.DIRECTORY_LISTING, settings.getDirectoryListing());
        assertEquals(ServerSettings.N_THREADS_DEFAULT, settings.getNThreads());
        assertEquals(ServerSettings.FILE_BUFFER_SIZE, settings.getFileBufferSize());
        assertEquals(ServerSettings.REQUEST_READ_TIMEOUT, settings.getRequestReadTimeout());
        assertEquals(ServerSettings.HEADER_READ_TIMEOUT, settings.getHeaderReadTimeout());
    }

    @Test
    void constructor_ReadConfigTrueWithAllProperties_OverridesDefaults() {
        // Real Properties instance used as backing store for the mock
        Properties backingProps = new Properties();

        try (MockedConstruction<Properties> mockedProps = mockConstruction(Properties.class, (mock, context) -> {
            doAnswer(invocation -> {
                backingProps.setProperty(ServerSettings.SERVER_PORT_PROP_NAME, "8080");
                backingProps.setProperty(ServerSettings.DOCUMENT_ROOT_PROP_NAME, "/var/www/html/");
                backingProps.setProperty(ServerSettings.DIRECTORY_LISTING_PROP_NAME, "n");
                backingProps.setProperty(ServerSettings.N_THREADS_PROP_NAME, "25");
                return null;
            }).when(mock).load(any(InputStream.class));

            when(mock.containsKey(any())).thenAnswer(inv -> backingProps.containsKey(inv.getArgument(0)));
            when(mock.getProperty(anyString())).thenAnswer(inv -> backingProps.getProperty(inv.getArgument(0)));
        })) {
            ServerSettings settings = new ServerSettings(true);

            assertEquals(8080, settings.getServerPort());
            assertEquals("/var/www/html/", settings.getDocumentRoot());
            assertFalse(settings.getDirectoryListing());
            assertEquals(25, settings.getNThreads());
            assertEquals(ServerSettings.FILE_BUFFER_SIZE, settings.getFileBufferSize());
            assertEquals(ServerSettings.REQUEST_READ_TIMEOUT, settings.getRequestReadTimeout());
            assertEquals(ServerSettings.HEADER_READ_TIMEOUT, settings.getHeaderReadTimeout());
        }
    }

    @Test
    void constructor_DirectoryListingYesUppercase_SetsDirectoryListingTrue() {
        Properties backingProps = new Properties();

        try (MockedConstruction<Properties> mockedProps = mockConstruction(Properties.class, (mock, context) -> {
            doAnswer(invocation -> {
                backingProps.setProperty(ServerSettings.DIRECTORY_LISTING_PROP_NAME, "Y");
                return null;
            }).when(mock).load(any(InputStream.class));

            when(mock.containsKey(any())).thenAnswer(inv -> backingProps.containsKey(inv.getArgument(0)));
            when(mock.getProperty(anyString())).thenAnswer(inv -> backingProps.getProperty(inv.getArgument(0)));
        })) {
            ServerSettings settings = new ServerSettings(true);

            assertTrue(settings.getDirectoryListing());
        }
    }

    @Test
    void constructor_EmptyPropertiesFile_KeepsDefaultSettings() {
        Properties backingProps = new Properties();

        try (MockedConstruction<Properties> mockedProps = mockConstruction(Properties.class, (mock, context) -> {
            when(mock.containsKey(any())).thenAnswer(inv -> backingProps.containsKey(inv.getArgument(0)));
            when(mock.getProperty(anyString())).thenAnswer(inv -> backingProps.getProperty(inv.getArgument(0)));
        })) {
            ServerSettings settings = new ServerSettings(true);

            assertEquals(ServerSettings.SERVER_PORT_DEFAULT, settings.getServerPort());
            assertEquals(ServerSettings.DOCUMENT_ROOT_DEFAULT, settings.getDocumentRoot());
            assertEquals(ServerSettings.DIRECTORY_LISTING, settings.getDirectoryListing());
            assertEquals(ServerSettings.N_THREADS_DEFAULT, settings.getNThreads());
        }
    }

    @Test
    void constructor_PropertiesLoadThrowsIOException_FallsBackToDefaults() {
        try (MockedConstruction<Properties> mockedProps = mockConstruction(Properties.class, (mock, context) -> {
            doThrow(new IOException("Simulated stream read error")).when(mock).load(any(InputStream.class));
        })) {
            ServerSettings settings = new ServerSettings(true);

            assertEquals(ServerSettings.SERVER_PORT_DEFAULT, settings.getServerPort());
            assertEquals(ServerSettings.DOCUMENT_ROOT_DEFAULT, settings.getDocumentRoot());
            assertEquals(ServerSettings.DIRECTORY_LISTING, settings.getDirectoryListing());
            assertEquals(ServerSettings.N_THREADS_DEFAULT, settings.getNThreads());
        }
    }
}
