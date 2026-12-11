package bookstore;

import java.nio.file.Path;

public final class App {
    private App() {
    }

    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        Path webRoot = Path.of(System.getenv().getOrDefault("WEB_ROOT", "web")).toAbsolutePath();

        Database.initialize();
        OrderService service = new OrderService();
        SimpleHttpServer server = new SimpleHttpServer(
            port,
            new ApiHandler(service),
            new StaticHandler(webRoot)
        );
        System.out.printf("Database=%s%n", Database.databaseName());
        server.serve();
    }
}
