package bookstore;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class AuthService {
    public static final String SESSION_COOKIE = "BOOKSTORE_SESSION";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int SESSION_SECONDS = 8 * 60 * 60;
    private static final Pattern LOGIN_PATTERN =
        Pattern.compile("[A-Za-z0-9_.-]{1,64}");
    private static final Pattern NEW_LOGIN_PATTERN =
        Pattern.compile("[A-Za-z0-9_.-]{3,64}");

    public LoginResult loginCustomer(String loginName, String password)
        throws SQLException {
        String login = normalizedLogin(loginName);
        String throttleKey = "CUSTOMER:" + login;
        LoginThrottle.check(throttleKey);
        String sql = """
            SELECT customer_id, login_name, password_hash, display_name,
                   credit_level, status, must_change_password
              FROM customer
             WHERE login_name = ?
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, login);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()
                    || !"ACTIVE".equals(resultSet.getString("status"))
                    || !PasswordHasher.verify(password, resultSet.getString("password_hash"))) {
                    LoginThrottle.failure(throttleKey);
                    throw new ApiException(401, "登录名或密码错误");
                }
                LoginThrottle.success(throttleKey);
                long customerId = resultSet.getLong("customer_id");
                String displayName = resultSet.getString("display_name");
                int creditLevel = resultSet.getInt("credit_level");
                return createSession(
                    connection,
                    "CUSTOMER",
                    customerId,
                    resultSet.getString("login_name"),
                    displayName,
                    creditLevel,
                    null,
                    resultSet.getBoolean("must_change_password")
                );
            }
        }
    }

    public LoginResult loginStaff(String loginName, String password)
        throws SQLException {
        String login = normalizedLogin(loginName);
        String throttleKey = "STAFF:" + login;
        LoginThrottle.check(throttleKey);
        String sql = """
            SELECT staff_id, username, password_hash, full_name, role_code,
                   is_active, must_change_password
              FROM staff_user
             WHERE username = ?
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, login);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()
                    || !resultSet.getBoolean("is_active")
                    || !PasswordHasher.verify(password, resultSet.getString("password_hash"))) {
                    LoginThrottle.failure(throttleKey);
                    throw new ApiException(401, "登录名或密码错误");
                }
                LoginThrottle.success(throttleKey);
                long staffId = resultSet.getLong("staff_id");
                try (PreparedStatement updateLogin = connection.prepareStatement(
                    "UPDATE staff_user SET last_login_at = CURRENT_TIMESTAMP(6) "
                        + "WHERE staff_id = ?"
                )) {
                    updateLogin.setLong(1, staffId);
                    updateLogin.executeUpdate();
                }
                return createSession(
                    connection,
                    "STAFF",
                    staffId,
                    resultSet.getString("username"),
                    resultSet.getString("full_name"),
                    -1,
                    resultSet.getString("role_code"),
                    resultSet.getBoolean("must_change_password")
                );
            }
        }
    }

    public AuthContext registerCustomer(Map<String, Object> request) throws SQLException {
        String loginName = normalizedNewLogin(Json.string(request, "loginName"));
        String password = Json.string(request, "password");
        String displayName = requiredText(request, "displayName", 80);
        String email = optionalText(request, "email", 254);
        String phone = optionalText(request, "phone", 30);
        String receiverName = requiredText(request, "receiverName", 80);
        String receiverPhone = requiredText(request, "receiverPhone", 30);
        String province = requiredText(request, "province", 60);
        String city = requiredText(request, "city", 60);
        String district = optionalText(request, "district", 60);
        String addressLine = requiredText(request, "addressLine", 300);
        PasswordPolicy.validate(password);

        String passwordHash = PasswordHasher.hash(password);
        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setAutoCommit(false);
            try (PreparedStatement check = connection.prepareStatement(
                "SELECT COUNT(*) FROM customer WHERE login_name = ?"
            )) {
                check.setString(1, loginName);
                try (ResultSet resultSet = check.executeQuery()) {
                    resultSet.next();
                    if (resultSet.getInt(1) > 0) {
                        throw new ApiException(409, "登录名已被使用");
                    }
                }
            }

            long customerId;
            try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO customer (
                    login_name, password_hash, display_name, email, phone,
                    credit_level, balance, status
                )
                VALUES (?, ?, ?, NULLIF(?, ''), NULLIF(?, ''), 1, 0, 'ACTIVE')
                """, Statement.RETURN_GENERATED_KEYS)) {
                insert.setString(1, loginName);
                insert.setString(2, passwordHash);
                insert.setString(3, displayName);
                insert.setString(4, email);
                insert.setString(5, phone);
                insert.executeUpdate();
                try (ResultSet keys = insert.getGeneratedKeys()) {
                    keys.next();
                    customerId = keys.getLong(1);
                }
            }

            try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO customer_address (
                    customer_id, receiver_name, receiver_phone, province,
                    city, district, address_line, is_default
                )
                VALUES (?, ?, ?, ?, ?, NULLIF(?, ''), ?, TRUE)
                """)) {
                insert.setLong(1, customerId);
                insert.setString(2, receiverName);
                insert.setString(3, receiverPhone);
                insert.setString(4, province);
                insert.setString(5, city);
                insert.setString(6, district);
                insert.setString(7, addressLine);
                insert.executeUpdate();
            }

            connection.commit();
            committed = true;
            return new AuthContext(
                "CUSTOMER",
                0,
                customerId,
                0,
                loginName,
                displayName,
                1,
                null,
                null,
                false
            );
        } catch (SQLException | RuntimeException exception) {
            if (!committed) {
                connection.rollback();
            }
            if (exception instanceof java.sql.SQLIntegrityConstraintViolationException) {
                throw new ApiException(409, "登录名或邮箱已被使用");
            }
            throw exception;
        } finally {
            connection.setAutoCommit(true);
            connection.close();
        }
    }

    public AuthContext authenticate(HttpRequest request) throws SQLException {
        String token = cookie(request, SESSION_COOKIE);
        if (token == null || token.isBlank()) {
            return null;
        }
        String tokenHash = sha256Hex(token);
        String sql = """
            SELECT s.principal_type, s.customer_id, s.staff_id, s.csrf_token,
                   s.expires_at, c.login_name, c.display_name, c.credit_level,
                   c.status AS customer_status,
                   c.must_change_password AS customer_must_change_password,
                   su.username, su.full_name, su.role_code, su.is_active,
                   su.must_change_password AS staff_must_change_password
              FROM app_session AS s
              LEFT JOIN customer AS c
                ON c.customer_id = s.customer_id
              LEFT JOIN staff_user AS su
                ON su.staff_id = s.staff_id
             WHERE s.token_hash = ?
               AND s.expires_at > CURRENT_TIMESTAMP(6)
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, tokenHash);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return null;
                }
                String type = resultSet.getString("principal_type");
                if ("CUSTOMER".equals(type)
                    && !"ACTIVE".equals(resultSet.getString("customer_status"))) {
                    return null;
                }
                if ("STAFF".equals(type) && !resultSet.getBoolean("is_active")) {
                    return null;
                }
                long customerId = resultSet.getLong("customer_id");
                long staffId = resultSet.getLong("staff_id");
                try (PreparedStatement touch = connection.prepareStatement(
                    "UPDATE app_session SET last_seen_at = CURRENT_TIMESTAMP(6) "
                        + "WHERE token_hash = ?"
                )) {
                    touch.setString(1, tokenHash);
                    touch.executeUpdate();
                }
                return new AuthContext(
                    type,
                    "CUSTOMER".equals(type) ? customerId : staffId,
                    customerId,
                    staffId,
                    "CUSTOMER".equals(type)
                        ? resultSet.getString("login_name")
                        : resultSet.getString("username"),
                    "CUSTOMER".equals(type)
                        ? resultSet.getString("display_name")
                        : resultSet.getString("full_name"),
                    resultSet.getInt("credit_level"),
                    resultSet.getString("role_code"),
                    resultSet.getString("csrf_token"),
                    "CUSTOMER".equals(type)
                        ? resultSet.getBoolean("customer_must_change_password")
                        : resultSet.getBoolean("staff_must_change_password")
                );
            }
        }
    }

    public Map<String, Object> changeCustomerPassword(
        long customerId,
        String currentPassword,
        String newPassword
    ) throws SQLException {
        PasswordPolicy.validate(newPassword);
        if (currentPassword == null || currentPassword.equals(newPassword)) {
            throw new ApiException(400, "新密码不能与当前密码相同");
        }
        String newHash = PasswordHasher.hash(newPassword);
        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setAutoCommit(false);
            String currentHash;
            try (PreparedStatement lock = connection.prepareStatement(
                "SELECT password_hash FROM customer WHERE customer_id = ? FOR UPDATE"
            )) {
                lock.setLong(1, customerId);
                try (ResultSet resultSet = lock.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new ApiException(404, "顾客账号不存在");
                    }
                    currentHash = resultSet.getString(1);
                }
            }
            if (!PasswordHasher.verify(currentPassword, currentHash)) {
                throw new ApiException(401, "当前密码错误");
            }
            try (PreparedStatement update = connection.prepareStatement("""
                UPDATE customer
                   SET password_hash = ?,
                       must_change_password = FALSE
                 WHERE customer_id = ?
                """)) {
                update.setString(1, newHash);
                update.setLong(2, customerId);
                update.executeUpdate();
            }
            try (PreparedStatement revoke = connection.prepareStatement(
                "DELETE FROM app_session WHERE customer_id = ?"
            )) {
                revoke.setLong(1, customerId);
                revoke.executeUpdate();
            }
            connection.commit();
            committed = true;
            return Map.of(
                "passwordChanged", true,
                "reloginRequired", true,
                "message", "密码已修改，请重新登录"
            );
        } catch (SQLException | RuntimeException exception) {
            if (!committed) {
                connection.rollback();
            }
            throw exception;
        } finally {
            connection.setAutoCommit(true);
            connection.close();
        }
    }

    public AuthContext requireCustomer(HttpRequest request) throws SQLException {
        AuthContext auth = authenticate(request);
        if (auth == null) {
            throw new ApiException(401, "请先登录顾客账号");
        }
        if (!auth.isCustomer()) {
            throw new ApiException(403, "该操作仅限顾客账号");
        }
        return auth;
    }

    public AuthContext requireStaff(HttpRequest request, String... roles)
        throws SQLException {
        AuthContext auth = authenticate(request);
        if (auth == null) {
            throw new ApiException(401, "请先登录员工账号");
        }
        if (!auth.isStaff()) {
            throw new ApiException(403, "该操作仅限书店员工");
        }
        if (roles.length > 0 && !Set.of(roles).contains(auth.staffRole())) {
            throw new ApiException(403, "当前员工角色无此操作权限");
        }
        return auth;
    }

    public void requireCsrf(HttpRequest request, AuthContext auth) {
        if (auth == null) {
            throw new ApiException(401, "会话已失效");
        }
        String supplied = request.headers().get("x-csrf-token");
        if (supplied == null || !MessageDigest.isEqual(
            supplied.getBytes(StandardCharsets.UTF_8),
            auth.csrfToken().getBytes(StandardCharsets.UTF_8)
        )) {
            throw new ApiException(403, "CSRF 校验失败，请刷新页面");
        }
    }

    public void logout(HttpRequest request) throws SQLException {
        String token = cookie(request, SESSION_COOKIE);
        if (token == null) {
            return;
        }
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(
                 "DELETE FROM app_session WHERE token_hash = ?"
             )) {
            statement.setString(1, sha256Hex(token));
            statement.executeUpdate();
        }
    }

    public static String sessionCookie(String token) {
        return SESSION_COOKIE
            + "="
            + token
            + "; Path=/; HttpOnly; SameSite=Strict; Max-Age="
            + SESSION_SECONDS;
    }

    public static String expiredSessionCookie() {
        return SESSION_COOKIE
            + "=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0";
    }

    private LoginResult createSession(
        Connection connection,
        String type,
        long principalId,
        String loginName,
        String displayName,
        int creditLevel,
        String roleCode,
        boolean mustChangePassword
    ) throws SQLException {
        String token = randomToken();
        String csrf = randomToken();
        String tokenHash = sha256Hex(token);
        long customerId = "CUSTOMER".equals(type) ? principalId : 0;
        long staffId = "STAFF".equals(type) ? principalId : 0;

        try (PreparedStatement cleanup = connection.prepareStatement(
            "DELETE FROM app_session WHERE expires_at <= CURRENT_TIMESTAMP(6)"
        )) {
            cleanup.executeUpdate();
        }
        try (PreparedStatement insert = connection.prepareStatement("""
            INSERT INTO app_session (
                token_hash, csrf_token, principal_type,
                customer_id, staff_id, expires_at
            )
            VALUES (?, ?, ?, NULLIF(?, 0), NULLIF(?, 0),
                    DATE_ADD(CURRENT_TIMESTAMP(6), INTERVAL ? SECOND))
            """)) {
            insert.setString(1, tokenHash);
            insert.setString(2, csrf);
            insert.setString(3, type);
            insert.setLong(4, customerId);
            insert.setLong(5, staffId);
            insert.setInt(6, SESSION_SECONDS);
            insert.executeUpdate();
        }
        return new LoginResult(
            new AuthContext(
                type,
                principalId,
                customerId,
                staffId,
                loginName,
                displayName,
                creditLevel,
                roleCode,
                csrf,
                mustChangePassword
            ),
            token,
            SESSION_SECONDS
        );
    }

    private String normalizedLogin(String loginName) {
        if (loginName == null || !LOGIN_PATTERN.matcher(loginName.trim()).matches()) {
            if (loginName != null && !loginName.isBlank()) {
                throw new ApiException(400, "登录名只能包含字母、数字、点、横线和下划线");
            }
            return "";
        }
        return loginName.trim();
    }

    private String normalizedNewLogin(String loginName) {
        if (loginName == null || !NEW_LOGIN_PATTERN.matcher(loginName.trim()).matches()) {
            throw new ApiException(400, "新登录名需为 3 至 64 位，只能包含字母、数字、点、横线和下划线");
        }
        return loginName.trim();
    }

    private String requiredText(Map<String, Object> request, String key, int maxLength) {
        String value = optionalText(request, key, maxLength);
        if (value == null) {
            throw new ApiException(400, key + " 不能为空");
        }
        return value;
    }

    private String optionalText(Map<String, Object> request, String key, int maxLength) {
        String value = Json.string(request, key);
        if (value == null || value.isBlank()) {
            return null;
        }
        value = value.trim();
        if (value.codePoints().count() > maxLength) {
            throw new ApiException(400, key + " 长度超过限制");
        }
        return value;
    }

    private String cookie(HttpRequest request, String name) {
        String header = request.headers().get("cookie");
        if (header == null || header.isBlank()) {
            return null;
        }
        for (String entry : header.split(";")) {
            String[] parts = entry.trim().split("=", 2);
            if (parts.length == 2 && parts[0].equals(name)) {
                return parts[1];
            }
        }
        return null;
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
