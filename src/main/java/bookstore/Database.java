package bookstore;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public final class Database {
    private static final String URL = firstNonBlank(
        System.getenv("DB_URL"),
        "jdbc:mysql://127.0.0.1:3306/online_bookstore"
            + "?useUnicode=true&characterEncoding=utf8"
            + "&serverTimezone=Asia/Shanghai&useSSL=false"
            + "&allowPublicKeyRetrieval=true"
    );
    private static final String USER = firstNonBlank(System.getenv("DB_USER"), "root");
    private static final String PASSWORD = System.getenv("DB_PASSWORD");

    private Database() {
    }

    public static void initialize() throws ClassNotFoundException {
        Class.forName("com.mysql.cj.jdbc.Driver");
    }

    public static Connection open() throws SQLException {
        if (PASSWORD == null || PASSWORD.isBlank()) {
            throw new SQLException("DB_PASSWORD environment variable is required");
        }
        Connection connection = DriverManager.getConnection(URL, USER, PASSWORD);
        connection.setAutoCommit(true);
        return connection;
    }

    public static String databaseName() {
        int query = URL.indexOf('?');
        String path = query >= 0 ? URL.substring(0, query) : URL;
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private static String firstNonBlank(String first, String fallback) {
        return first == null || first.isBlank() ? fallback : first;
    }
}
