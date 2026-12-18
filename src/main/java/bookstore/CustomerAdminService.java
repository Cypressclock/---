package bookstore;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class CustomerAdminService {
    public List<Map<String, Object>> listCustomers() throws SQLException {
        String sql = """
            SELECT c.customer_id, c.login_name, c.display_name, c.email,
                   c.phone, c.balance, c.credit_level, cp.level_name,
                   cp.discount_rate, cp.allow_credit, cp.credit_limit,
                   c.status, c.must_change_password,
                   COUNT(a.address_id) AS address_count
              FROM customer AS c
              JOIN credit_policy AS cp
                ON cp.credit_level = c.credit_level
              LEFT JOIN customer_address AS a
                ON a.customer_id = c.customer_id
             GROUP BY c.customer_id, c.login_name, c.display_name, c.email,
                      c.phone, c.balance, c.credit_level, cp.level_name,
                      cp.discount_rate, cp.allow_credit, cp.credit_limit,
                      c.status, c.must_change_password
             ORDER BY c.customer_id
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            List<Map<String, Object>> rows = new ArrayList<>();
            while (resultSet.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("customerId", resultSet.getLong("customer_id"));
                row.put("loginName", resultSet.getString("login_name"));
                row.put("displayName", resultSet.getString("display_name"));
                row.put("email", resultSet.getString("email"));
                row.put("phone", resultSet.getString("phone"));
                row.put("balance", resultSet.getBigDecimal("balance"));
                row.put("creditLevel", resultSet.getInt("credit_level"));
                row.put("levelName", resultSet.getString("level_name"));
                row.put("discountRate", resultSet.getBigDecimal("discount_rate"));
                row.put("allowCredit", resultSet.getBoolean("allow_credit"));
                row.put("creditLimit", resultSet.getBigDecimal("credit_limit"));
                row.put("status", resultSet.getString("status"));
                row.put("mustChangePassword", resultSet.getBoolean("must_change_password"));
                row.put("addressCount", resultSet.getInt("address_count"));
                rows.add(row);
            }
            return rows;
        }
    }

    public Map<String, Object> adjustBalance(
        long actorStaffId,
        long customerId,
        Map<String, Object> request
    ) throws SQLException {
        BigDecimal amount;
        try {
            amount = new BigDecimal(String.valueOf(request.get("amount")))
                .setScale(2, RoundingMode.UNNECESSARY);
        } catch (RuntimeException exception) {
            throw new ApiException(400, "调整金额无效，最多保留两位小数");
        }
        if (amount.compareTo(BigDecimal.ZERO) == 0
            || amount.abs().compareTo(new BigDecimal("1000000.00")) > 0) {
            throw new ApiException(400, "单次余额调整不能为 0，且绝对值不能超过 1000000.00 元");
        }
        String reason = text(request, "reason", 200);
        if (reason == null) {
            reason = amount.signum() > 0 ? "管理员增加余额" : "管理员扣减余额";
        }
        String idempotencyKey = idempotencyKey(Json.string(request, "idempotencyKey"));
        String referenceNo = "ADJUST-" + idempotencyKey;

        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            connection.setAutoCommit(false);
            CustomerPolicy row = lockCustomerPolicy(connection, customerId);
            try (PreparedStatement existing = connection.prepareStatement("""
                SELECT customer_id, amount, balance_after
                  FROM account_transaction
                 WHERE reference_no = ?
                """)) {
                existing.setString(1, referenceNo);
                try (ResultSet resultSet = existing.executeQuery()) {
                    if (resultSet.next()) {
                        if (resultSet.getLong("customer_id") != customerId) {
                            throw new ApiException(409, "调整请求号已被其他账号使用");
                        }
                        connection.commit();
                        committed = true;
                        return orderedMap(
                            "customerId", customerId,
                            "balance", resultSet.getBigDecimal("balance_after"),
                            "amount", resultSet.getBigDecimal("amount"),
                            "idempotent", true,
                            "message", "余额调整已成功，无需重复提交"
                        );
                    }
                }
            }

            BigDecimal newBalance = row.balance().add(amount)
                .setScale(2, RoundingMode.HALF_UP);
            validateBalance(newBalance, row.allowCredit(), row.creditLimit());
            try (PreparedStatement update = connection.prepareStatement(
                "UPDATE customer SET balance = ? WHERE customer_id = ?"
            )) {
                update.setBigDecimal(1, newBalance);
                update.setLong(2, customerId);
                update.executeUpdate();
            }
            try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO account_transaction (
                    customer_id, order_id, txn_type, amount, balance_after,
                    reference_no, description
                )
                VALUES (?, NULL, 'ADJUSTMENT', ?, ?, ?, ?)
                """)) {
                insert.setLong(1, customerId);
                insert.setBigDecimal(2, amount);
                insert.setBigDecimal(3, newBalance);
                insert.setString(4, referenceNo);
                insert.setString(5, "管理员[" + actorStaffId + "]" + reason);
                insert.executeUpdate();
            }
            audit(connection, actorStaffId, customerId, "ADJUST_BALANCE", orderedMap(
                "amount", amount,
                "balanceBefore", row.balance(),
                "balanceAfter", newBalance,
                "reason", reason
            ));
            connection.commit();
            committed = true;
            return orderedMap(
                "customerId", customerId,
                "balance", newBalance,
                "amount", amount,
                "idempotent", false,
                "message", "顾客余额已更新"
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

    public Map<String, Object> setCreditLevel(
        long actorStaffId,
        long customerId,
        int creditLevel
    ) throws SQLException {
        if (creditLevel < 1 || creditLevel > 5) {
            throw new ApiException(400, "信用等级必须在 1 至 5 之间");
        }
        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setAutoCommit(false);
            CustomerPolicy customer = lockCustomerPolicy(connection, customerId);
            CreditRule rule = lockCreditRule(connection, creditLevel);
            validateBalance(customer.balance(), rule.allowCredit(), rule.creditLimit());
            try (PreparedStatement update = connection.prepareStatement(
                "UPDATE customer SET credit_level = ? WHERE customer_id = ?"
            )) {
                update.setInt(1, creditLevel);
                update.setLong(2, customerId);
                update.executeUpdate();
            }
            audit(connection, actorStaffId, customerId, "SET_CREDIT_LEVEL", orderedMap(
                "oldCreditLevel", customer.creditLevel(),
                "newCreditLevel", creditLevel
            ));
            connection.commit();
            committed = true;
            return orderedMap(
                "customerId", customerId,
                "creditLevel", creditLevel,
                "message", "顾客信用等级已更新"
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
        long customerId,
        boolean active
    ) throws SQLException {
        String newStatus = active ? "ACTIVE" : "BLOCKED";
        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setAutoCommit(false);
            lockCustomerPolicy(connection, customerId);
            try (PreparedStatement update = connection.prepareStatement(
                "UPDATE customer SET status = ? WHERE customer_id = ?"
            )) {
                update.setString(1, newStatus);
                update.setLong(2, customerId);
                update.executeUpdate();
            }
            if (!active) {
                try (PreparedStatement revoke = connection.prepareStatement(
                    "DELETE FROM app_session WHERE customer_id = ?"
                )) {
                    revoke.setLong(1, customerId);
                    revoke.executeUpdate();
                }
            }
            audit(connection, actorStaffId, customerId, "SET_STATUS", orderedMap(
                "active", active,
                "status", newStatus
            ));
            connection.commit();
            committed = true;
            return orderedMap(
                "customerId", customerId,
                "active", active,
                "status", newStatus,
                "message", active ? "顾客账号已启用" : "顾客账号已停用"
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
        long customerId,
        String newPassword
    ) throws SQLException {
        PasswordPolicy.validate(newPassword);
        String hash = PasswordHasher.hash(newPassword);
        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setAutoCommit(false);
            lockCustomerPolicy(connection, customerId);
            try (PreparedStatement update = connection.prepareStatement("""
                UPDATE customer
                   SET password_hash = ?,
                       must_change_password = TRUE
                 WHERE customer_id = ?
                """)) {
                update.setString(1, hash);
                update.setLong(2, customerId);
                update.executeUpdate();
            }
            try (PreparedStatement revoke = connection.prepareStatement(
                "DELETE FROM app_session WHERE customer_id = ?"
            )) {
                revoke.setLong(1, customerId);
                revoke.executeUpdate();
            }
            audit(connection, actorStaffId, customerId, "RESET_PASSWORD", Map.of());
            connection.commit();
            committed = true;
            return orderedMap(
                "customerId", customerId,
                "mustChangePassword", true,
                "message", "顾客密码已重置，原会话已失效，下次登录必须修改密码"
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

    private CustomerPolicy lockCustomerPolicy(Connection connection, long customerId)
        throws SQLException {
        String sql = """
            SELECT c.customer_id, c.balance, c.credit_level,
                   cp.allow_credit, cp.credit_limit
              FROM customer AS c
              JOIN credit_policy AS cp
                ON cp.credit_level = c.credit_level
             WHERE c.customer_id = ?
             FOR UPDATE
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, customerId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new ApiException(404, "顾客账号不存在");
                }
                return new CustomerPolicy(
                    resultSet.getLong("customer_id"),
                    resultSet.getBigDecimal("balance"),
                    resultSet.getInt("credit_level"),
                    resultSet.getBoolean("allow_credit"),
                    resultSet.getBigDecimal("credit_limit")
                );
            }
        }
    }

    private CreditRule lockCreditRule(Connection connection, int creditLevel)
        throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
            SELECT allow_credit, credit_limit
              FROM credit_policy
             WHERE credit_level = ?
             FOR SHARE
            """)) {
            statement.setInt(1, creditLevel);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new ApiException(409, "信用策略不存在");
                }
                return new CreditRule(
                    resultSet.getBoolean("allow_credit"),
                    resultSet.getBigDecimal("credit_limit")
                );
            }
        }
    }

    private void validateBalance(
        BigDecimal balance,
        boolean allowCredit,
        BigDecimal creditLimit
    ) {
        if (balance.signum() < 0
            && (!allowCredit
                || (creditLimit != null
                    && balance.compareTo(creditLimit.negate()) < 0))) {
            throw new ApiException(409, "调整后余额超过顾客信用规则允许的范围");
        }
    }

    private void audit(
        Connection connection,
        long actorStaffId,
        long customerId,
        String action,
        Map<String, Object> detail
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
            INSERT INTO customer_admin_audit (
                actor_staff_id, target_customer_id, action, detail
            )
            VALUES (?, ?, ?, CAST(? AS JSON))
            """)) {
            statement.setLong(1, actorStaffId);
            statement.setLong(2, customerId);
            statement.setString(3, action);
            statement.setString(4, Json.stringify(detail));
            statement.executeUpdate();
        }
    }

    private String text(Map<String, Object> request, String key, int maxLength) {
        String value = Json.string(request, key);
        if (value == null || value.isBlank()) {
            return null;
        }
        value = value.trim();
        if (value.codePointCount(0, value.length()) > maxLength) {
            throw new ApiException(400, key + " 长度超过限制");
        }
        return value;
    }

    private String idempotencyKey(String value) {
        if (value == null || !value.matches("[A-Za-z0-9_-]{8,40}")) {
            value = UUID.randomUUID().toString();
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

    private record CustomerPolicy(
        long customerId,
        BigDecimal balance,
        int creditLevel,
        boolean allowCredit,
        BigDecimal creditLimit
    ) {
    }

    private record CreditRule(boolean allowCredit, BigDecimal creditLimit) {
    }
}
