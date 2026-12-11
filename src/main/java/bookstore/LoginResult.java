package bookstore;

public record LoginResult(
    AuthContext auth,
    String sessionToken,
    int maxAgeSeconds
) {
}
