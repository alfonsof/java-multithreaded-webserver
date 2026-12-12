package webserver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link HttpHeadersBuilder} using JUnit 5.
 */
class HttpHeadersBuilderTest {

    @Test
    void build_DefaultValues_ReturnsHttp11200OkWithBlankCrlfLine() {
        String raw = new HttpHeadersBuilder().build();

        assertEquals("HTTP/1.1 200 OK\r\n\r\n", raw);
    }

    @Test
    void build_FullResponseConfiguration_PreservesInsertionOrderAndFormatting() {
        String raw = new HttpHeadersBuilder()
                .httpVersion("1.0")
                .status(200, "OK")
                .header("Server", "JavaWebServer")
                .contentType("text/html; charset=UTF-8")
                .contentLength(42L)
                .connectionClose(true)
                .build();

        String expected = "HTTP/1.0 200 OK\r\n"
                + "Server: JavaWebServer\r\n"
                + "Content-Type: text/html; charset=UTF-8\r\n"
                + "Content-Length: 42\r\n"
                + "Connection: close\r\n"
                + "\r\n";

        assertEquals(expected, raw);
    }

    @Test
    void connectionClose_False_SetsKeepAlive() {
        HttpHeadersBuilder builder = new HttpHeadersBuilder().connectionClose(false);

        assertEquals("keep-alive", builder.asMap().get("Connection"));
    }

    @Test
    void header_DuplicateName_ReplacesValueAndKeepsPosition() {
        String raw = new HttpHeadersBuilder()
                .header("Server", "OldServer")
                .contentLength(10)
                .header("Server", "NewServer")
                .build();

        String expected = "HTTP/1.1 200 OK\r\n"
                + "Server: NewServer\r\n"
                + "Content-Length: 10\r\n"
                + "\r\n";

        assertEquals(expected, raw);
    }

    @Test
    void dateNow_AddsValidRfc1123GmtDateHeader() {
        HttpHeadersBuilder builder = new HttpHeadersBuilder().dateNow();
        String dateHeader = builder.asMap().get("Date");

        assertNotNull(dateHeader);
        assertTrue(dateHeader.endsWith(" GMT"));
        ZonedDateTime parsed = ZonedDateTime.parse(dateHeader, DateTimeFormatter.RFC_1123_DATE_TIME);
        assertNotNull(parsed);
    }

    @Test
    void location_ValidUri_SetsLocationHeaderAndTrimsWhitespace() {
        String raw = new HttpHeadersBuilder()
                .status(301, "Moved Permanently")
                .location("  /docs/?page=1  ")
                .contentLength(0)
                .build();

        assertTrue(raw.startsWith("HTTP/1.1 301 Moved Permanently\r\n"));
        assertTrue(raw.contains("Location: /docs/?page=1\r\n"));
        assertTrue(raw.contains("Content-Length: 0\r\n"));
    }

    @Test
    void asMap_ReturnsUnmodifiableSnapshot() {
        HttpHeadersBuilder builder = new HttpHeadersBuilder().header("Server", "JavaWebServer");
        Map<String, String> snapshot = builder.asMap();

        assertEquals("JavaWebServer", snapshot.get("Server"));
        assertThrows(UnsupportedOperationException.class, () -> snapshot.put("X-Test", "1"));

        builder.header("X-Extra", "value");
        assertEquals(1, snapshot.size());
    }

    @Test
    void httpVersion_NullOrInvalid_ThrowsException() {
        HttpHeadersBuilder builder = new HttpHeadersBuilder();

        assertThrows(NullPointerException.class, () -> builder.httpVersion(null));
        assertThrows(IllegalArgumentException.class, () -> builder.httpVersion(""));
        assertThrows(IllegalArgumentException.class, () -> builder.httpVersion("   "));
        assertThrows(IllegalArgumentException.class, () -> builder.httpVersion("1.1\r\nX-Injected: bad"));
    }

    @Test
    void status_OutOfRangeOrInvalidReasonPhrase_ThrowsException() {
        HttpHeadersBuilder builder = new HttpHeadersBuilder();

        assertThrows(IllegalArgumentException.class, () -> builder.status(99, "Too Low"));
        assertThrows(IllegalArgumentException.class, () -> builder.status(600, "Too High"));
        assertThrows(NullPointerException.class, () -> builder.status(200, null));
        assertThrows(IllegalArgumentException.class, () -> builder.status(200, ""));
        assertThrows(IllegalArgumentException.class, () -> builder.status(200, "OK\r\nBad: header"));
    }

    @Test
    void header_NullOrInvalidNameOrValue_ThrowsException() {
        HttpHeadersBuilder builder = new HttpHeadersBuilder();

        assertThrows(NullPointerException.class, () -> builder.header(null, "val"));
        assertThrows(NullPointerException.class, () -> builder.header("Name", null));
        assertThrows(IllegalArgumentException.class, () -> builder.header("", "val"));
        assertThrows(IllegalArgumentException.class, () -> builder.header("   ", "val"));
        assertThrows(IllegalArgumentException.class, () -> builder.header("Bad:Name", "val"));
        assertThrows(IllegalArgumentException.class, () -> builder.header("Bad\r\nName", "val"));
        assertThrows(IllegalArgumentException.class, () -> builder.header("Name", "val\r\nInjected: 1"));
        assertThrows(IllegalArgumentException.class, () -> builder.header("Name", "val\nInjected: 1"));
        assertThrows(IllegalArgumentException.class, () -> builder.header("Bad:Name", "val"));
        assertThrows(IllegalArgumentException.class, () -> builder.header("Name", "val\u007F"));
    }

    @Test
    void header_ValueWithHorizontalTab_IsAllowed() {
        String raw = new HttpHeadersBuilder()
                .header("X-Custom", "part1\tpart2")
                .build();

        assertTrue(raw.contains("X-Custom: part1\tpart2\r\n"));
    }

    @Test
    void contentLength_Negative_ThrowsException() {
        HttpHeadersBuilder builder = new HttpHeadersBuilder();

        assertThrows(IllegalArgumentException.class, () -> builder.contentLength(-1L));
    }

    @Test
    void location_NullBlankOrControlChars_ThrowsException() {
        HttpHeadersBuilder builder = new HttpHeadersBuilder();

        assertThrows(NullPointerException.class, () -> builder.location(null));
        assertThrows(IllegalArgumentException.class, () -> builder.location(""));
        assertThrows(IllegalArgumentException.class, () -> builder.location("   "));
        assertThrows(IllegalArgumentException.class, () -> builder.location("/path\r\nSet-Cookie: evil=1"));
    }
}