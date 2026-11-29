package webserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.IOException;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link WebServerException} using JUnit 5.
 */
class WebServerExceptionTest {

    @Test
    void defaultConstructor_CreatesExceptionWithNullMessageAndCause() {
        WebServerException exception = new WebServerException();

        assertInstanceOf(RuntimeException.class, exception);
        assertNull(exception.getMessage());
        assertNull(exception.getCause());
    }

    @Test
    void messageConstructor_SetsDetailMessage() {
        String message = "Server initialization failed";
        WebServerException exception = new WebServerException(message);

        assertEquals(message, exception.getMessage());
        assertNull(exception.getCause());
    }

    @Test
    void messageAndCauseConstructor_SetsDetailMessageAndCause() {
        String message = "Unable to bind port";
        Throwable cause = new IOException("Address already in use");
        WebServerException exception = new WebServerException(message, cause);

        assertEquals(message, exception.getMessage());
        assertSame(cause, exception.getCause());
    }

    @Test
    void causeConstructor_SetsCause() {
        Throwable cause = new IOException("Connection reset");
        WebServerException exception = new WebServerException(cause);

        assertSame(cause, exception.getCause());
        assertEquals(cause.toString(), exception.getMessage());
    }
}
