package bookstore;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class SimpleHttpServer {
    private static final int MAX_HEADER_BYTES = 16 * 1024;
    private static final int MAX_BODY_BYTES = 10_000_000;

    private final int port;
    private final ApiHandler apiHandler;
    private final StaticHandler staticHandler;
    private final ExecutorService executor;

    public SimpleHttpServer(
        int port,
        ApiHandler apiHandler,
        StaticHandler staticHandler
    ) {
        this.port = port;
        this.apiHandler = apiHandler;
        this.staticHandler = staticHandler;
        this.executor = Executors.newFixedThreadPool(
            Math.max(4, Runtime.getRuntime().availableProcessors())
        );
    }

    public void serve() throws IOException {
        try (ServerSocket serverSocket = new ServerSocket()) {
            serverSocket.setReuseAddress(true);
            String bindHost = System.getenv().getOrDefault("HOST", "127.0.0.1");
            serverSocket.bind(new InetSocketAddress(bindHost, port));
            System.out.printf(
                "Bookstore server started at http://%s:%d%n",
                bindHost,
                port
            );
            while (!serverSocket.isClosed()) {
                Socket socket = serverSocket.accept();
                executor.submit(() -> handle(socket));
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private void handle(Socket socket) {
        try (socket;
             BufferedInputStream input = new BufferedInputStream(socket.getInputStream());
             OutputStream output = socket.getOutputStream()) {
            socket.setSoTimeout(15_000);
            ParsedRequest parsed = parseRequest(input);
            HttpResponse response;
            if (parsed.request().path().startsWith("/api/")) {
                response = apiHandler.handle(parsed.request());
            } else {
                response = staticHandler.handle(parsed.request());
            }
            writeResponse(output, parsed.method(), response);
        } catch (BadRequestException exception) {
            writeError(socket, 400, exception.getMessage());
        } catch (Exception exception) {
            exception.printStackTrace(System.err);
            writeError(socket, 500, "Internal Server Error");
        }
    }

    private void writeError(Socket socket, int status, String message) {
        try {
            writeResponse(socket.getOutputStream(), "GET", HttpResponse.text(status, message));
        } catch (IOException ignored) {
            // The connection is already unusable.
        }
    }

    private ParsedRequest parseRequest(InputStream input) throws IOException {
        ByteArrayOutputStream headerBytes = new ByteArrayOutputStream();
        int matched = 0;
        while (headerBytes.size() < MAX_HEADER_BYTES) {
            int value = input.read();
            if (value < 0) {
                throw new BadRequestException("Incomplete HTTP request");
            }
            headerBytes.write(value);
            int expected = switch (matched) {
                case 0 -> '\r';
                case 1 -> '\n';
                case 2 -> '\r';
                default -> '\n';
            };
            matched = value == expected ? matched + 1 : (value == '\r' ? 1 : 0);
            if (matched == 4) {
                break;
            }
        }
        if (matched != 4) {
            throw new BadRequestException("HTTP headers are too large");
        }

        String headerText = headerBytes.toString(StandardCharsets.ISO_8859_1);
        String[] lines = headerText.split("\\r\\n");
        String[] requestLine = lines[0].split(" ");
        if (requestLine.length != 3 || !requestLine[2].startsWith("HTTP/")) {
            throw new BadRequestException("Invalid HTTP request line");
        }

        Map<String, String> headers = new LinkedHashMap<>();
        for (int index = 1; index < lines.length; index++) {
            int colon = lines[index].indexOf(':');
            if (colon > 0) {
                headers.put(
                    lines[index].substring(0, colon).trim().toLowerCase(Locale.ROOT),
                    lines[index].substring(colon + 1).trim()
                );
            }
        }

        String contentLengthValue = headers.get("content-length");
        int contentLength = 0;
        if (contentLengthValue != null && !contentLengthValue.isBlank()) {
            try {
                contentLength = Integer.parseInt(contentLengthValue);
            } catch (NumberFormatException exception) {
                throw new BadRequestException("Invalid Content-Length");
            }
        }
        if (contentLength < 0 || contentLength > MAX_BODY_BYTES) {
            throw new BadRequestException("Request body is too large");
        }
        byte[] body = input.readNBytes(contentLength);
        if (body.length != contentLength) {
            throw new BadRequestException("Incomplete request body");
        }

        String target = requestLine[1];
        URI uri;
        try {
            uri = URI.create(target);
        } catch (IllegalArgumentException exception) {
            throw new BadRequestException("Invalid request target");
        }
        String path = uri.getPath() == null || uri.getPath().isBlank()
            ? "/"
            : uri.getPath();
        return new ParsedRequest(
            new HttpRequest(
                requestLine[0].toUpperCase(Locale.ROOT),
                path,
                uri.getRawQuery(),
                headers,
                body
            ),
            requestLine[0]
        );
    }

    private void writeResponse(
        OutputStream output,
        String method,
        HttpResponse response
    ) throws IOException {
        String reason = switch (response.status()) {
            case 200 -> "OK";
            case 201 -> "Created";
            case 400 -> "Bad Request";
            case 401 -> "Unauthorized";
            case 403 -> "Forbidden";
            case 404 -> "Not Found";
            case 405 -> "Method Not Allowed";
            case 409 -> "Conflict";
            case 413 -> "Payload Too Large";
            case 429 -> "Too Many Requests";
            case 500 -> "Internal Server Error";
            default -> "Response";
        };
        StringBuilder headers = new StringBuilder();
        headers.append("HTTP/1.1 ")
            .append(response.status())
            .append(' ')
            .append(reason)
            .append("\r\n");
        for (Map.Entry<String, String> header : response.headers().entrySet()) {
            headers.append(header.getKey())
                .append(": ")
                .append(header.getValue())
                .append("\r\n");
        }
        headers.append("Content-Length: ")
            .append(response.body().length)
            .append("\r\n");
        headers.append("Connection: close\r\n\r\n");
        output.write(headers.toString().getBytes(StandardCharsets.ISO_8859_1));
        if (!"HEAD".equals(method)) {
            output.write(response.body());
        }
        output.flush();
    }

    private record ParsedRequest(HttpRequest request, String method) {
    }

    private static final class BadRequestException extends IOException {
        private BadRequestException(String message) {
            super(message);
        }
    }
}
