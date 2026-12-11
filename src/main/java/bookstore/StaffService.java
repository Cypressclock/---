package bookstore;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class StaffService {
    private static final Set<String> ROLES = Set.of(
        "ADMIN",
        "CATALOG",
        "PURCHASE",
        "SALES",
        "WAREHOUSE"
    );
    private static final Pattern USERNAME_PATTERN =
        Pattern.compile("[A-Za-z0-9_.-]{3,64}");

    public List<Map<String, Object>> listStaff() throws SQLException {
        String sql = """
            SELECT staff_id, username, full_name, role_code, is_active,
                   must_change_password, created_by_staff_id,
                   last_login_at, created_at
              FROM staff_user
             ORDER BY staff_id
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            java.util.ArrayList<Map<String, Object>> rows = new java.util.ArrayList<>();
            while (resultSet.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("staffId", resultSet.getLong("staff_id"));
                row.put("username", resultSet.getString("username"));
                row.put("fullName", resultSet.getString("full_name"));
                row.put("roleCode", resultSet.getString("role_code"));
                row.put("active", resultSet.getBoolean("is_active"));
                row.put("mustChangePassword", resultSet.getBoolean("must_change_password"));
                long creator = resultSet.getLong("created_by_staff_id");
                row.put("createdByStaffId", resultSet.wasNull() ? null : creator);
                var lastLogin = resultSet.getTimestamp("last_login_at");
                row.put("lastLoginAt", lastLogin == null
                    ? null
                    : lastLogin.toLocalDateTime().toString());
                row.put("createdAt", resultSet.getTimestamp("created_at")
                    .toLocalDateTime().toString());
                rows.add(row);
            }
            return rows;
        }
    }

    public Map<String, Object> createStaff(
        long actorStaffId,
        Map<String, Object> request
    ) throws SQLException {
        String username = username(Json.string(request, "username"));
        String fullName = requiredText(request, "fullName", 80);
        String roleCode = role(Json.string(request, "roleCode"));
        String password = Json.string(request, "initialPassword");
        PasswordPolicy.validate(password);
        String passwordHash = PasswordHasher.hash(password);

        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setAutoCommit(false);
            long staffId;
            try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO staff_user (
                    username, password_hash, full_name, role_code,
                    is_active, must_change_password, created_by_staff_id
                )
                VALUES (?, ?, ?, ?, TRUE, TRUE, ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
                insert.setString(1, username);
                insert.setString(2, passwordHash);
                insert.setString(3, fullName);
                insert.setString(4, roleCode);
                insert.setLong(5, actorStaffId);
                insert.executeUpdate();
                try (ResultSet keys = insert.getGeneratedKeys()) {
                    keys.next();
                    staffId = keys.getLong(1);
                }
            } catch (java.sql.SQLIntegrityConstraintViolationException exception) {
                throw new ApiException(409, "员工用户名已存在");
            }
            audit(connection, actorStaffId, staffId, "CREATE", Map.of(
                "username", username,
                "fullName", fullName,
                "roleCode", roleCode
            ));
            connection.commit();
            committed = true;
            return orderedMap(
                "staffId", staffId,
                "username", username,
                "fullName", fullName,
                "roleCode", roleCode,
                "active", true,
                "mustChangePassword", true,
                "message", "员工账号已创建，首次登录必须修改密码"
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

    public Map<String, Object> setActive(
        long actorStaffId,
        long targetStaffId,
        boolean active
    ) throws SQLException {
        if (actorStaffId == targetStaffId && !active) {
            throw new ApiException(409, "不能停用当前登录的管理员账号");
        }
        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setAutoCommit(false);
            StaffRow target = lockStaff(connection, targetStaffId);
            if (!active && "ADMIN".equals(target.roleCode())) {
                requireAnotherActiveAdmin(connection, targetStaffId);
            }
            try (PreparedStatement update = connection.prepareStatement(
                "UPDATE staff_user SET is_active = ? WHERE staff_id = ?"
            )) {
                update.setBoolean(1, active);
                update.setLong(2, targetStaffId);
                update.executeUpdate();
            }
            if (!active) {
                try (PreparedStatement revoke = connection.prepareStatement(
                    "DELETE FROM app_session WHERE staff_id = ?"
                )) {
                    revoke.setLong(1, targetStaffId);
                    revoke.executeUpdate();
                }
            }
            audit(connection, actorStaffId, targetStaffId, "SET_ACTIVE", Map.of(
                "active", active
            ));
            connection.commit();
            committed = true;
            return orderedMap(
                "staffId", targetStaffId,
                "active", active,
                "message", active ? "员工账号已启用" : "员工账号已停用"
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

    public Map<String, Object> setRole(
        long actorStaffId,
        long targetStaffId,
        String requestedRole
    ) throws SQLException {
        String newRole = role(requestedRole);
        if (actorStaffId == targetStaffId && !"ADMIN".equals(newRole)) {
            throw new ApiException(409, "不能降低当前登录管理员的角色");
        }
        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setAutoCommit(false);
            StaffRow target = lockStaff(connection, targetStaffId);
            if ("ADMIN".equals(target.roleCode())
                && !"ADMIN".equals(newRole)
                && target.active()) {
                requireAnotherActiveAdmin(connection, targetStaffId);
            }
            try (PreparedStatement update = connection.prepareStatement(
                "UPDATE staff_user SET role_code = ? WHERE staff_id = ?"
            )) {
                update.setString(1, newRole);
                update.setLong(2, targetStaffId);
                update.executeUpdate();
            }
            audit(connection, actorStaffId, targetStaffId, "SET_ROLE", Map.of(
                "oldRoleCode", target.roleCode(),
                "newRoleCode", newRole
            ));
            connection.commit();
            committed = true;
            return orderedMap(
                "staffId", targetStaffId,
                "roleCode", newRole,
                "message", "员工角色已更新"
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

    public Map<String, Object> resetPassword(
        long actorStaffId,
        long targetStaffId,
        String newPassword
    ) throws SQLException {
        PasswordPolicy.validate(newPassword);
        String hash = PasswordHasher.hash(newPassword);
        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setAutoCommit(false);
            lockStaff(connection, targetStaffId);
            try (PreparedStatement update = connection.prepareStatement("""
                UPDATE staff_user
                   SET password_hash = ?,
                       must_change_password = TRUE
                 WHERE staff_id = ?
                """)) {
                update.setString(1, hash);
                update.setLong(2, targetStaffId);
                update.executeUpdate();
            }
            try (PreparedStatement revoke = connection.prepareStatement(
                "DELETE FROM app_session WHERE staff_id = ?"
            )) {
                revoke.setLong(1, targetStaffId);
                revoke.executeUpdate();
            }
            audit(connection, actorStaffId, targetStaffId, "RESET_PASSWORD", Map.of());
            connection.commit();
            committed = true;
            return orderedMap(
                "staffId", targetStaffId,
                "mustChangePassword", true,
                "message", "密码已重置，员工原会话已失效，下次登录必须修改密码"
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

    public Map<String, Object> changeOwnPassword(
        long staffId,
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
                "SELECT password_hash FROM staff_user WHERE staff_id = ? FOR UPDATE"
            )) {
                lock.setLong(1, staffId);
                try (ResultSet resultSet = lock.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new ApiException(404, "员工账号不存在");
                    }
                    currentHash = resultSet.getString(1);
                }
            }
            if (!PasswordHasher.verify(currentPassword, currentHash)) {
                throw new ApiException(401, "当前密码错误");
            }
            try (PreparedStatement update = connection.prepareStatement("""
                UPDATE staff_user
                   SET password_hash = ?,
                       must_change_password = FALSE
                 WHERE staff_id = ?
                """)) {
                update.setString(1, newHash);
                update.setLong(2, staffId);
                update.executeUpdate();
            }
            try (PreparedStatement revoke = connection.prepareStatement(
                "DELETE FROM app_session WHERE staff_id = ?"
            )) {
                revoke.setLong(1, staffId);
                revoke.executeUpdate();
            }
            audit(connection, staffId, staffId, "CHANGE_PASSWORD", Map.of());
            connection.commit();
            committed = true;
            return orderedMap(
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

    private StaffRow lockStaff(Connection connection, long staffId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
            SELECT staff_id, username, role_code, is_active
              FROM staff_user
             WHERE staff_id = ?
             FOR UPDATE
            """)) {
            statement.setLong(1, staffId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new ApiException(404, "员工账号不存在");
                }
                return new StaffRow(
                    resultSet.getLong("staff_id"),
                    resultSet.getString("username"),
                    resultSet.getString("role_code"),
                    resultSet.getBoolean("is_active")
                );
            }
        }
    }

    private void requireAnotherActiveAdmin(Connection connection, long excludedId)
        throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
            SELECT COUNT(*)
              FROM staff_user
             WHERE role_code = 'ADMIN'
               AND is_active = TRUE
               AND staff_id <> ?
            """)) {
            statement.setLong(1, excludedId);
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                if (resultSet.getInt(1) == 0) {
                    throw new ApiException(409, "系统必须至少保留一名启用的管理员");
                }
            }
        }
    }

    private void audit(
        Connection connection,
        long actorStaffId,
        long targetStaffId,
        String action,
        Map<String, Object> detail
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
            INSERT INTO staff_admin_audit (
                actor_staff_id, target_staff_id, action, detail
            )
            VALUES (?, ?, ?, CAST(? AS JSON))
            """)) {
            statement.setLong(1, actorStaffId);
            statement.setLong(2, targetStaffId);
            statement.setString(3, action);
            statement.setString(4, Json.stringify(detail));
            statement.executeUpdate();
        }
    }

    private String username(String value) {
        if (value == null || !USERNAME_PATTERN.matcher(value.trim()).matches()) {
            throw new ApiException(400, "员工用户名只能包含字母、数字、点、横线和下划线");
        }
        return value.trim();
    }

    private String role(String value) {
        if (value == null || !ROLES.contains(value)) {
            throw new ApiException(400, "无效的员工角色");
        }
        return value;
    }

    private String requiredText(Map<String, Object> request, String key, int maxLength) {
        String value = Json.string(request, key);
        if (value == null || value.isBlank()) {
            throw new ApiException(400, key + " 不能为空");
        }
        value = value.trim();
        if (value.codePoints().count() > maxLength) {
            throw new ApiException(400, key + " 长度超过限制");
        }
        return value;
    }

    private static Map<String, Object> orderedMap(Object... values) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int index = 0; index < values.length; index += 2) {
            map.put(String.valueOf(values[index]), values[index + 1]);
        }
        return map;
    }

    private record StaffRow(
        long staffId,
        String username,
        String roleCode,
        boolean active
    ) {
    }
}
