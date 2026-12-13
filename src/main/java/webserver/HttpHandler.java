package webserver;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.Socket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Manages the HTTP request and response lifecycle for a client connection.
 *
 * @author Alfonso Fernandez-Barandiaran
 */
public class HttpHandler {

    private static final Logger logger = LoggerFactory.getLogger(HttpHandler.class);
    private final ServerSettings serverSettings;
    private final Socket clientSocket;

    /**
     * Constructs a new {@code HttpHandler} instance.
     *
     * @param serverSettings settings of the web server
     * @param clientSocket   socket representing the client connection
     */
    public HttpHandler(ServerSettings serverSettings, Socket clientSocket) {
        this.serverSettings = serverSettings;
        this.clientSocket = clientSocket;
    }

    /**
     * Handles the client connection by reading the HTTP request, processing it,
     * and writing the corresponding HTTP response.
     *
     * @throws IOException if an input or output exception occurs during communication
     */
    public void handleConnection() throws IOException {
        // Writer, streams and socket are always closed when the method ends, also if an exception is
        // thrown (in that order; if one of them fails to close, the others are still closed)
        try (clientSocket;
             InputStream input = clientSocket.getInputStream();
             OutputStream output = clientSocket.getOutputStream();
             Writer writer = new OutputStreamWriter(output)) {
            final BufferedReader reader = new BufferedReader(new InputStreamReader(input));
            final Request request = new Request(serverSettings, clientSocket, input, reader);
            final Response response = new Response(serverSettings, request, output, writer);

            try {
                logger.trace("read()");
                if (request.readRequest()) {
                    logger.trace("handleConnection - writeResponse");
                    response.writeResponse();
                } else { // Wrong message in read()
                    logger.trace("handleConnection - Bad Request Response");
                    // Bad Request Response
                    response.writeErrorResponse(writer, Response.DEFAULT_HTTP_VERSION, 400);
                }
            } catch (SocketTimeoutException e) {
                logger.trace("handleConnection - SocketTimeoutException - Request Timeout Response: ", e);
                // Request Timeout Response
                response.writeErrorResponse(writer, Response.DEFAULT_HTTP_VERSION, 408);
            } catch (SocketException e) {
                logger.trace("handleConnection - SocketException - Internal Server Error Response: ", e);
                // Internal Server Error Response
                response.writeErrorResponse(writer, Response.DEFAULT_HTTP_VERSION, 500);
            }
        }
    }
}
