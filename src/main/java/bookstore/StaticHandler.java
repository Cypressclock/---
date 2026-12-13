package bookstore;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class StaticHandler {
    private static final Map<String, String> CONTENT_TYPES = Map.of(
        "html", "text/html; charset=utf-8",
        "css", "text/css; charset=utf-8",
        "js", "application/javascript; charset=utf-8",
        "svg", "image/svg+xml",
        "png", "image/png",
        "jpg", "image/jpeg",
        "jpeg", "image/jpeg",
        "webp", "image/webp",
        "gif", "image/gif",
        "ico", "image/x-icon"
    );

    private final Path webRoot;

    public StaticHandler(Path webRoot) {
        this.webRoot = webRoot.normalize().toAbsolutePath();
    }

    public HttpResponse handle(HttpRequest request) throws IOException {
        if (!"GET".equals(request.method()) && !"HEAD".equals(request.method())) {
            return HttpResponse.text(405, "Method Not Allowed");
        }
        String requestPath = request.path();
        String relative = requestPath.equals("/") ? "index.html" : requestPath.substring(1);
        Path file = webRoot.resolve(relative).normalize();
        if (!file.startsWith(webRoot) || !Files.isRegularFile(file)) {
            return HttpResponse.text(404, "Not Found");
        }

        String fileName = file.getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        String extension = dot >= 0 ? fileName.substring(dot + 1).toLowerCase() : "";
        String contentType = CONTENT_TYPES.getOrDefault(
            extension,
            "application/octet-stream"
        );
        return HttpResponse.bytes(200, contentType, Files.readAllBytes(file));
    }
}
