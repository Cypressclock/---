package bookstore;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class OrderService {
    private static final DateTimeFormatter NUMBER_TIME =
        DateTimeFormatter.ofPattern("yyyyMMddHHmmss", Locale.ROOT);
    private static final int MAX_COVER_BYTES = 5 * 1024 * 1024;

    public Map<String, Object> health() throws SQLException {
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(
                 "SELECT VERSION(), DATABASE(), NOW()"
             );
             ResultSet resultSet = statement.executeQuery()) {
            resultSet.next();
            return orderedMap(
                "status", "ok",
                "version", resultSet.getString(1),
                "database", resultSet.getString(2),
                "serverTime", resultSet.getTimestamp(3).toLocalDateTime().toString()
            );
        }
    }

    public List<Map<String, Object>> books(String query) throws SQLException {
        String search = query == null ? "" : query.trim();
        if (search.length() > 80) {
            throw new ApiException(400, "搜索内容不能超过 80 个字符");
        }
        String like = "%" + search + "%";
        String sql = """
            SELECT book_id, isbn, title, publisher_name, series_name,
                   author_list, keyword_list, price, status, cover_url,
                   total_on_hand, total_reserved, available_quantity
              FROM v_book_catalog
             WHERE status IN ('ON_SALE', 'PREORDER')
               AND (? = ''
                    OR title LIKE ?
                    OR isbn LIKE ?
                    OR author_list LIKE ?
                    OR keyword_list LIKE ?
                    OR publisher_name LIKE ?)
             ORDER BY
               CASE status WHEN 'ON_SALE' THEN 0 ELSE 1 END,
               available_quantity DESC,
               book_id
             LIMIT 80
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, search);
            statement.setString(2, like);
            statement.setString(3, like);
            statement.setString(4, like);
            statement.setString(5, like);
            statement.setString(6, like);
            return queryMaps(statement, resultSet -> {
                long bookId = resultSet.getLong("book_id");
                Map<String, Object> book = new LinkedHashMap<>();
                book.put("bookId", bookId);
                book.put("isbn", resultSet.getString("isbn"));
                book.put("title", resultSet.getString("title"));
                book.put("publisher", resultSet.getString("publisher_name"));
                book.put("series", resultSet.getString("series_name"));
                book.put("authors", resultSet.getString("author_list"));
                book.put("keywords", resultSet.getString("keyword_list"));
                book.put("price", resultSet.getBigDecimal("price"));
                book.put("status", resultSet.getString("status"));
                book.put("coverUrl", resultSet.getString("cover_url"));
                book.put("onHand", resultSet.getInt("total_on_hand"));
                book.put("reserved", resultSet.getInt("total_reserved"));
                book.put("available", resultSet.getInt("available_quantity"));
                book.put("coverTone", (int) (bookId % 6));
                return book;
            });
        }
    }

    public List<Map<String, Object>> publishers() throws SQLException {
        String sql = """
            SELECT publisher_id, publisher_code, publisher_name
              FROM publisher
             ORDER BY publisher_name
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            return queryMaps(statement, resultSet -> orderedMap(
                "publisherId", resultSet.getLong("publisher_id"),
                "publisherCode", resultSet.getString("publisher_code"),
                "publisherName", resultSet.getString("publisher_name")
            ));
        }
    }

    public Map<String, Object> saveBookCover(Map<String, Object> request)
        throws IOException {
        String dataUrl = Json.string(request, "dataUrl");
        if (dataUrl == null || !dataUrl.startsWith("data:image/")) {
            throw new ApiException(400, "请上传有效的图片文件");
        }
        int comma = dataUrl.indexOf(',');
        if (comma < 0) {
            throw new ApiException(400, "图片数据格式不正确");
        }
        String metadata = dataUrl.substring(5, comma);
        String base64 = dataUrl.substring(comma + 1);
        String extension;
        if (metadata.startsWith("image/jpeg")) {
            extension = ".jpg";
        } else if (metadata.startsWith("image/png")) {
            extension = ".png";
        } else if (metadata.startsWith("image/webp")) {
            extension = ".webp";
        } else if (metadata.startsWith("image/gif")) {
            extension = ".gif";
        } else {
            throw new ApiException(400, "仅支持 JPG、PNG、WebP 或 GIF 封面");
        }
        if (!metadata.endsWith(";base64")) {
            throw new ApiException(400, "图片编码格式不正确");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException exception) {
            throw new ApiException(400, "图片数据损坏，请重新上传");
        }
        if (bytes.length == 0) {
            throw new ApiException(400, "封面文件为空");
        }
        if (bytes.length > MAX_COVER_BYTES) {
            throw new ApiException(400, "封面不能超过 5MB");
        }
        Path uploadRoot = Path.of(
            System.getenv().getOrDefault("WEB_ROOT", "web")
        ).toAbsolutePath().resolve("uploads");
        Files.createDirectories(uploadRoot);
        String fileName = UUID.randomUUID().toString().replace("-", "") + extension;
        Files.write(
            uploadRoot.resolve(fileName),
            bytes,
            StandardOpenOption.CREATE_NEW
        );
        return orderedMap(
            "coverUrl", "/uploads/" + fileName,
            "size", bytes.length
        );
    }

    public Map<String, Object> createBook(long staffId, Map<String, Object> request)
        throws SQLException {
        String isbn = requiredText(request, "isbn", 20, "ISBN");
        String title = requiredText(request, "title", 255, "书名");
        String publisherName = requiredText(request, "publisherName", 150, "出版社");
        String seriesName = optionalText(request, "seriesName", 150);
        if (seriesName != null && seriesName.isBlank()) {
            seriesName = null;
        }
        Long supplierId = optionalLong(request, "supplierId");
        String supplierBookCode = optionalText(request, "supplierBookCode", 64);
        if (supplierBookCode != null && supplierBookCode.isBlank()) {
            supplierBookCode = null;
        }
        BigDecimal supplierPurchasePrice = optionalDecimal(
            request, "purchasePrice", "供货价"
        );
        if (supplierPurchasePrice != null
            && supplierPurchasePrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new ApiException(400, "供货价不能为负数");
        }
        int supplierLeadTimeDays = intField(
            request, "leadTimeDays", 3, "到货天数", 0, 365
        );
        String coverUrl = optionalText(request, "coverUrl", 1024);
        if (coverUrl != null && !coverUrl.isBlank()
            && !coverUrl.matches("/uploads/[A-Za-z0-9._-]+")) {
            throw new ApiException(400, "封面地址无效，请重新上传");
        }
        if (coverUrl != null && coverUrl.isBlank()) {
            coverUrl = null;
        }
        BigDecimal price = decimalField(request, "price", "定价");
        if (price.compareTo(BigDecimal.ZERO) < 0) {
            throw new ApiException(400, "定价不能为负数");
        }
        if (price.compareTo(new BigDecimal("99999999.99")) > 0) {
            throw new ApiException(400, "定价超出允许范围");
        }
        if (price.scale() > 2) {
            throw new ApiException(400, "定价最多保留两位小数");
        }
        String status = optionalText(request, "status", 20);
        if (status == null || status.isBlank()) {
            status = "ON_SALE";
        }
        if (!List.of("ON_SALE", "PREORDER", "OFF_SALE").contains(status)) {
            throw new ApiException(400, "上架状态无效");
        }
        String publicationDate = optionalText(request, "publicationDate", 10);
        if (publicationDate != null && !publicationDate.isBlank()) {
            try {
                java.time.LocalDate.parse(publicationDate);
            } catch (java.time.format.DateTimeParseException exception) {
                throw new ApiException(400, "出版日期格式应为 YYYY-MM-DD");
            }
        } else {
            publicationDate = null;
        }
        String contents = optionalText(request, "tableOfContents", 4000);
        int initialStock = intField(request, "initialStock", 0, "初始库存", 0, 1_000_000);
        int minStock = intField(request, "minStock", 0, "最低库存", 0, 1_000_000);
        List<String> authors = splitText(request, "authors", "[,，、;；/\\n]+", 4, 120, "作者");
        List<String> keywords = splitText(request, "keywords", "[,，、;；/\\n]+", 10, 50, "关键词");

        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            connection.setAutoCommit(false);

            try (PreparedStatement statement = connection.prepareStatement(
                "SELECT book_id FROM book WHERE isbn = ? FOR UPDATE"
            )) {
                statement.setString(1, isbn);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (resultSet.next()) {
                        throw new ApiException(409, "ISBN " + isbn + " 已登记，请勿重复添加");
                    }
                }
            }

            if (supplierId != null) {
                try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT supplier_id FROM supplier
                     WHERE supplier_id = ? AND status = 'ACTIVE'
                    """)) {
                    statement.setLong(1, supplierId);
                    try (ResultSet resultSet = statement.executeQuery()) {
                        if (!resultSet.next()) {
                            throw new ApiException(400, "供应商不存在或已停用");
                        }
                    }
                }
            }
            long publisherId = ensurePublisher(connection, publisherName);
            Long seriesId = seriesName == null
                ? null
                : ensureSeries(connection, seriesName);
            long bookId;
            try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO book (
                    isbn, title, publisher_id, series_id, price, publication_date,
                    table_of_contents, cover_url, status
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
                statement.setString(1, isbn);
                statement.setString(2, title);
                statement.setLong(3, publisherId);
                if (seriesId == null) {
                    statement.setNull(4, Types.BIGINT);
                } else {
                    statement.setLong(4, seriesId);
                }
                statement.setBigDecimal(5, price);
                if (publicationDate == null) {
                    statement.setNull(6, Types.DATE);
                } else {
                    statement.setString(6, publicationDate);
                }
                if (contents == null || contents.isBlank()) {
                    statement.setNull(7, Types.VARCHAR);
                } else {
                    statement.setString(7, contents);
                }
                if (coverUrl == null) {
                    statement.setNull(8, Types.VARCHAR);
                } else {
                    statement.setString(8, coverUrl);
                }
                statement.setString(9, status);
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    keys.next();
                    bookId = keys.getLong(1);
                }
            }

            for (int index = 0; index < authors.size(); index++) {
                long authorId = ensureAuthor(connection, authors.get(index));
                try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO book_author (book_id, author_order, author_id)
                    VALUES (?, ?, ?)
                    """)) {
                    statement.setLong(1, bookId);
                    statement.setInt(2, index + 1);
                    statement.setLong(3, authorId);
                    statement.executeUpdate();
                }
            }

            for (int index = 0; index < keywords.size(); index++) {
                long keywordId = ensureKeyword(connection, keywords.get(index));
                try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO book_keyword (book_id, keyword_order, keyword_id)
                    VALUES (?, ?, ?)
                    """)) {
                    statement.setLong(1, bookId);
                    statement.setInt(2, index + 1);
                    statement.setLong(3, keywordId);
                    statement.executeUpdate();
                }
            }

            long locationId = ensureLocation(connection, "MAIN-A");
            try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO inventory (
                    book_id, location_id, quantity_on_hand, quantity_reserved, min_stock
                )
                VALUES (?, ?, ?, 0, ?)
                """)) {
                statement.setLong(1, bookId);
                statement.setLong(2, locationId);
                statement.setInt(3, initialStock);
                statement.setInt(4, minStock);
                statement.executeUpdate();
            }

            if (initialStock > 0) {
                try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO inventory_movement (
                        book_id, location_id, movement_type, quantity_change,
                        reference_type, reference_id, operator_staff_id, note
                    )
                    VALUES (?, ?, 'ADJUSTMENT', ?, 'BOOK_REGISTER', ?, ?, '新书登记初始入库')
                    """)) {
                    statement.setLong(1, bookId);
                    statement.setLong(2, locationId);
                    statement.setInt(3, initialStock);
                    statement.setLong(4, bookId);
                    statement.setLong(5, staffId);
                    statement.executeUpdate();
                }
            }

            BigDecimal purchasePrice = supplierPurchasePrice;
            if (supplierId != null) {
                if (purchasePrice == null) {
                    purchasePrice = price.multiply(new BigDecimal("0.68"))
                        .setScale(2, RoundingMode.HALF_UP);
                }
                try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO book_supplier (
                        book_id, supplier_id, supplier_book_code,
                        purchase_price, lead_time_days, is_active
                    )
                    VALUES (?, ?, ?, ?, ?, TRUE)
                    ON DUPLICATE KEY UPDATE
                        supplier_book_code = VALUES(supplier_book_code),
                        purchase_price = VALUES(purchase_price),
                        lead_time_days = VALUES(lead_time_days),
                        is_active = TRUE
                    """)) {
                    statement.setLong(1, bookId);
                    statement.setLong(2, supplierId);
                    if (supplierBookCode == null) {
                        statement.setNull(3, Types.VARCHAR);
                    } else {
                        statement.setString(3, supplierBookCode);
                    }
                    statement.setBigDecimal(4, purchasePrice);
                    statement.setInt(5, supplierLeadTimeDays);
                    statement.executeUpdate();
                }
            }

            connection.commit();
            committed = true;
            return orderedMap(
                "bookId", bookId,
                "isbn", isbn,
                "title", title,
                "publisherName", publisherName,
                "seriesName", seriesName,
                "supplierId", supplierId,
                "authorCount", authors.size(),
                "keywordCount", keywords.size(),
                "initialStock", initialStock,
                "minStock", minStock,
                "coverUrl", coverUrl,
                "locationCode", "MAIN-A",
                "message", "新书《" + title + "》已登记"
            );
        } catch (SQLException exception) {
            if (exception.getErrorCode() == 1062) {
                throw new ApiException(409, "ISBN、出版社或丛书编码已存在，请检查后重试");
            }
            throw exception;
        } catch (RuntimeException exception) {
            rollbackQuietly(connection);
            throw exception;
        } finally {
            if (!committed) {
                rollbackQuietly(connection);
            }
            connection.close();
        }
    }

    public List<Map<String, Object>> customers() throws SQLException {
        String sql = """
            SELECT c.customer_id, c.display_name, c.credit_level,
                   cp.level_name, cp.discount_rate, cp.allow_credit,
                   cp.credit_limit, c.balance, c.status
              FROM customer AS c
              JOIN credit_policy AS cp
                ON cp.credit_level = c.credit_level
             WHERE c.status = 'ACTIVE'
             ORDER BY c.customer_id
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            return queryMaps(statement, resultSet -> {
                Map<String, Object> customer = new LinkedHashMap<>();
                customer.put("customerId", resultSet.getLong("customer_id"));
                customer.put("displayName", resultSet.getString("display_name"));
                customer.put("creditLevel", resultSet.getInt("credit_level"));
                customer.put("levelName", resultSet.getString("level_name"));
                customer.put("discountRate", resultSet.getBigDecimal("discount_rate"));
                customer.put("allowCredit", resultSet.getBoolean("allow_credit"));
                customer.put("creditLimit", resultSet.getBigDecimal("credit_limit"));
                customer.put("balance", resultSet.getBigDecimal("balance"));
                customer.put("status", resultSet.getString("status"));
                return customer;
            });
        }
    }

    public Map<String, Object> updateCustomerProfile(
        long customerId,
        Map<String, Object> request
    ) throws SQLException {
        String displayName = requiredText(request, "displayName", 80, "称呼");
        String email = optionalText(request, "email", 254);
        if (email != null && email.isBlank()) {
            email = null;
        }
        if (email != null && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new ApiException(400, "邮箱格式不正确");
        }
        String phone = optionalText(request, "phone", 30);
        if (phone != null && phone.isBlank()) {
            phone = null;
        }
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement("""
                 UPDATE customer
                    SET display_name = ?, email = ?, phone = ?
                  WHERE customer_id = ?
                 """)) {
            statement.setString(1, displayName);
            if (email == null) {
                statement.setNull(2, Types.VARCHAR);
            } else {
                statement.setString(2, email);
            }
            if (phone == null) {
                statement.setNull(3, Types.VARCHAR);
            } else {
                statement.setString(3, phone);
            }
            statement.setLong(4, customerId);
            if (statement.executeUpdate() == 0) {
                throw new ApiException(404, "顾客不存在");
            }
        } catch (SQLException exception) {
            if (exception.getErrorCode() == 1062) {
                throw new ApiException(409, "该邮箱已被其他顾客使用");
            }
            throw exception;
        }
        return customerProfile(customerId);
    }

    public List<Map<String, Object>> saveAddress(
        long customerId,
        Map<String, Object> request
    ) throws SQLException {
        Long addressId = optionalLong(request, "addressId");
        String receiverName = requiredText(request, "receiverName", 80, "收货人");
        String receiverPhone = requiredText(request, "receiverPhone", 30, "联系电话");
        String province = requiredText(request, "province", 60, "省份");
        String city = requiredText(request, "city", 60, "城市");
        String district = optionalText(request, "district", 60);
        if (district != null && district.isBlank()) {
            district = null;
        }
        String addressLine = requiredText(request, "addressLine", 300, "详细地址");
        boolean isDefault = booleanField(request, "isDefault", false);

        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setAutoCommit(false);
            if (addressId != null) {
                try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT address_id FROM customer_address
                     WHERE address_id = ? AND customer_id = ? AND is_active = TRUE
                     FOR UPDATE
                    """)) {
                    statement.setLong(1, addressId);
                    statement.setLong(2, customerId);
                    try (ResultSet resultSet = statement.executeQuery()) {
                        if (!resultSet.next()) {
                            throw new ApiException(404, "收货地址不存在");
                        }
                    }
                }
            }
            if (isDefault) {
                try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE customer_address SET is_default = FALSE
                     WHERE customer_id = ?
                    """)) {
                    statement.setLong(1, customerId);
                    statement.executeUpdate();
                }
            }
            long savedId;
            if (addressId == null) {
                try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO customer_address (
                        customer_id, receiver_name, receiver_phone, province,
                        city, district, address_line, is_default
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                    statement.setLong(1, customerId);
                    statement.setString(2, receiverName);
                    statement.setString(3, receiverPhone);
                    statement.setString(4, province);
                    statement.setString(5, city);
                    if (district == null) {
                        statement.setNull(6, Types.VARCHAR);
                    } else {
                        statement.setString(6, district);
                    }
                    statement.setString(7, addressLine);
                    statement.setBoolean(8, isDefault);
                    statement.executeUpdate();
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        keys.next();
                        savedId = keys.getLong(1);
                    }
                }
            } else {
                savedId = addressId;
                try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE customer_address
                       SET receiver_name = ?, receiver_phone = ?, province = ?,
                           city = ?, district = ?, address_line = ?, is_default = ?
                     WHERE address_id = ? AND customer_id = ?
                    """)) {
                    statement.setString(1, receiverName);
                    statement.setString(2, receiverPhone);
                    statement.setString(3, province);
                    statement.setString(4, city);
                    if (district == null) {
                        statement.setNull(5, Types.VARCHAR);
                    } else {
                        statement.setString(5, district);
                    }
                    statement.setString(6, addressLine);
                    statement.setBoolean(7, isDefault);
                    statement.setLong(8, savedId);
                    statement.setLong(9, customerId);
                    statement.executeUpdate();
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COUNT(*) FROM customer_address
                 WHERE customer_id = ? AND is_active = TRUE AND is_default = TRUE
                """)) {
                statement.setLong(1, customerId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    if (resultSet.getInt(1) == 0) {
                        try (PreparedStatement update = connection.prepareStatement("""
                            UPDATE customer_address SET is_default = TRUE
                             WHERE address_id = ? AND customer_id = ?
                            """)) {
                            update.setLong(1, savedId);
                            update.setLong(2, customerId);
                            update.executeUpdate();
                        }
                    }
                }
            }
            connection.commit();
            committed = true;
        } catch (RuntimeException | SQLException exception) {
            rollbackQuietly(connection);
            throw exception;
        } finally {
            if (!committed) {
                rollbackQuietly(connection);
            }
            connection.close();
        }
        return addresses(customerId);
    }

    public List<Map<String, Object>> setDefaultAddress(
        long customerId,
        long addressId
    ) throws SQLException {
        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement("""
                SELECT address_id FROM customer_address
                 WHERE address_id = ? AND customer_id = ? AND is_active = TRUE
                 FOR UPDATE
                """)) {
                statement.setLong(1, addressId);
                statement.setLong(2, customerId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new ApiException(404, "收货地址不存在");
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE customer_address SET is_default = FALSE
                 WHERE customer_id = ?
                """)) {
                statement.setLong(1, customerId);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE customer_address SET is_default = TRUE
                 WHERE address_id = ? AND customer_id = ?
                """)) {
                statement.setLong(1, addressId);
                statement.setLong(2, customerId);
                statement.executeUpdate();
            }
            connection.commit();
            committed = true;
        } catch (RuntimeException | SQLException exception) {
            rollbackQuietly(connection);
            throw exception;
        } finally {
            if (!committed) {
                rollbackQuietly(connection);
            }
            connection.close();
        }
        return addresses(customerId);
    }

    public List<Map<String, Object>> deleteAddress(
        long customerId,
        long addressId
    ) throws SQLException {
        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setAutoCommit(false);
            int total;
            try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COUNT(*) FROM customer_address
                 WHERE customer_id = ? AND is_active = TRUE
                """)) {
                statement.setLong(1, customerId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    total = resultSet.getInt(1);
                }
            }
            if (total <= 1) {
                throw new ApiException(400, "至少保留一个收货地址");
            }
            boolean wasDefault;
            try (PreparedStatement statement = connection.prepareStatement("""
                SELECT is_default FROM customer_address
                 WHERE address_id = ? AND customer_id = ? AND is_active = TRUE
                 FOR UPDATE
                """)) {
                statement.setLong(1, addressId);
                statement.setLong(2, customerId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new ApiException(404, "收货地址不存在");
                    }
                    wasDefault = resultSet.getBoolean(1);
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE customer_address
                   SET is_active = FALSE, is_default = FALSE
                 WHERE address_id = ? AND customer_id = ?
                """)) {
                statement.setLong(1, addressId);
                statement.setLong(2, customerId);
                statement.executeUpdate();
            }
            if (wasDefault) {
                try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE customer_address SET is_default = TRUE
                     WHERE customer_id = ? AND is_active = TRUE
                     ORDER BY address_id LIMIT 1
                    """)) {
                    statement.setLong(1, customerId);
                    statement.executeUpdate();
                }
            }
            connection.commit();
            committed = true;
        } catch (RuntimeException | SQLException exception) {
            rollbackQuietly(connection);
            throw exception;
        } finally {
            if (!committed) {
                rollbackQuietly(connection);
            }
            connection.close();
        }
        return addresses(customerId);
    }

    public List<Map<String, Object>> addresses(long customerId) throws SQLException {
        String sql = """
            SELECT address_id, receiver_name, receiver_phone, province, city,
                   district, address_line, is_default
              FROM customer_address
             WHERE customer_id = ? AND is_active = TRUE
             ORDER BY is_default DESC, address_id
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, customerId);
            return queryMaps(statement, resultSet -> {
                Map<String, Object> address = new LinkedHashMap<>();
                address.put("addressId", resultSet.getLong("address_id"));
                address.put("receiverName", resultSet.getString("receiver_name"));
                address.put("receiverPhone", resultSet.getString("receiver_phone"));
                address.put("province", resultSet.getString("province"));
                address.put("city", resultSet.getString("city"));
                address.put("district", resultSet.getString("district"));
                address.put("addressLine", resultSet.getString("address_line"));
                address.put("isDefault", resultSet.getBoolean("is_default"));
                return address;
            });
        }
    }

    public List<Map<String, Object>> customerOrders(long customerId) throws SQLException {
        return listOrders(customerId, 50);
    }

    public List<Map<String, Object>> adminOrders() throws SQLException {
        return listOrders(null, 100);
    }

    public List<Map<String, Object>> inventory() throws SQLException {
        String sql = """
            SELECT book_id, isbn, title, total_on_hand, total_reserved,
                   available_quantity, total_min_stock, below_min_stock
              FROM v_inventory_availability
             ORDER BY below_min_stock DESC, available_quantity, book_id
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            return queryMaps(statement, resultSet -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("bookId", resultSet.getLong("book_id"));
                row.put("isbn", resultSet.getString("isbn"));
                row.put("title", resultSet.getString("title"));
                row.put("onHand", resultSet.getInt("total_on_hand"));
                row.put("reserved", resultSet.getInt("total_reserved"));
                row.put("available", resultSet.getInt("available_quantity"));
                row.put("minStock", resultSet.getInt("total_min_stock"));
                row.put("belowMinStock", resultSet.getBoolean("below_min_stock"));
                return row;
            });
        }
    }

    public List<Map<String, Object>> shortages() throws SQLException {
        String sql = """
            SELECT sr.shortage_id, sr.source, sr.requested_quantity, sr.status,
                   sr.registered_at, sr.book_id, sr.requested_isbn,
                   sr.requested_title, sr.requested_publisher,
                   COALESCE(b.isbn, sr.requested_isbn) AS isbn,
                   COALESCE(b.title, sr.requested_title) AS title,
                   s.supplier_name, c.display_name AS customer_name
              FROM shortage_request AS sr
              LEFT JOIN book AS b
                ON b.book_id = sr.book_id
              LEFT JOIN supplier AS s
                ON s.supplier_id = sr.supplier_id
              LEFT JOIN customer AS c
                ON c.customer_id = sr.customer_id
             WHERE sr.status IN ('OPEN', 'ORDERED')
             ORDER BY sr.registered_at DESC
             LIMIT 100
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            return queryMaps(statement, resultSet -> {
                Object bookId = resultSet.getObject("book_id");
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("shortageId", resultSet.getLong("shortage_id"));
                row.put("source", resultSet.getString("source"));
                row.put("quantity", resultSet.getInt("requested_quantity"));
                row.put("status", resultSet.getString("status"));
                row.put("registeredAt", resultSet.getTimestamp("registered_at")
                    .toLocalDateTime().toString());
                row.put("bookId", bookId);
                row.put("isbn", resultSet.getString("isbn"));
                row.put("title", resultSet.getString("title"));
                row.put("publisher", resultSet.getString("requested_publisher"));
                row.put("supplierName", resultSet.getString("supplier_name"));
                row.put("customerName", resultSet.getString("customer_name"));
                row.put("catalogBook", bookId != null);
                return row;
            });
        }
    }

    public Map<String, Object> createShortage(
        Long customerId,
        Map<String, Object> request
    ) throws SQLException {
        Long bookId = optionalLong(request, "bookId");
        String isbn = optionalText(request, "isbn", 20);
        if (isbn != null && isbn.isBlank()) {
            isbn = null;
        }
        if (bookId == null && isbn != null) {
            try (Connection connection = Database.open();
                 PreparedStatement statement = connection.prepareStatement("""
                     SELECT book_id FROM book WHERE isbn = ?
                     """)) {
                statement.setString(1, isbn);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (resultSet.next()) {
                        bookId = resultSet.getLong(1);
                    }
                }
            }
        }
        String title = optionalText(request, "title", 255);
        if (title != null && title.isBlank()) {
            title = null;
        }
        String publisher = optionalText(request, "publisher", 150);
        if (publisher != null && publisher.isBlank()) {
            publisher = null;
        }
        Long supplierId = optionalLong(request, "supplierId");
        int quantity = intField(request, "quantity", 0, "需求数量", 1, 100_000);
        String note = optionalText(request, "note", 500);
        if (note != null && note.isBlank()) {
            note = null;
        }

        if (bookId != null) {
            try (Connection connection = Database.open();
                 PreparedStatement statement = connection.prepareStatement("""
                     SELECT b.title, b.isbn, p.publisher_name
                       FROM book AS b
                       LEFT JOIN publisher AS p
                         ON p.publisher_id = b.publisher_id
                      WHERE b.book_id = ?
                     """)) {
                statement.setLong(1, bookId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new ApiException(404, "图书不存在");
                    }
                    if (title == null) {
                        title = resultSet.getString("title");
                    }
                    if (isbn == null) {
                        isbn = resultSet.getString("isbn");
                    }
                    if (publisher == null) {
                        publisher = resultSet.getString("publisher_name");
                    }
                }
            }
        }
        if (bookId == null && title == null) {
            throw new ApiException(400, "目录外缺书必须填写书名");
        }

        String source = customerId == null ? "MANUAL" : "CUSTOMER";
        if (customerId != null) {
            String duplicateSql = bookId == null
                ? """
                  SELECT shortage_id FROM shortage_request
                   WHERE customer_id = ? AND source = 'CUSTOMER'
                     AND status IN ('OPEN', 'ORDERED') AND book_id IS NULL
                     AND COALESCE(requested_isbn, '') = COALESCE(?, '')
                     AND COALESCE(requested_title, '') = COALESCE(?, '')
                   LIMIT 1
                  """
                : """
                  SELECT shortage_id FROM shortage_request
                   WHERE customer_id = ? AND source = 'CUSTOMER'
                     AND status IN ('OPEN', 'ORDERED') AND book_id = ?
                   LIMIT 1
                  """;
            try (Connection connection = Database.open();
                 PreparedStatement statement = connection.prepareStatement(duplicateSql)) {
                statement.setLong(1, customerId);
                if (bookId == null) {
                    statement.setString(2, isbn);
                    statement.setString(3, title);
                } else {
                    statement.setLong(2, bookId);
                }
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (resultSet.next()) {
                        throw new ApiException(409, "该图书已在缺书/询价登记中，请勿重复提交");
                    }
                }
            }
        }

        long shortageId;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement("""
                 INSERT INTO shortage_request (
                     book_id, requested_isbn, requested_title, requested_publisher,
                     customer_id, supplier_id, source, requested_quantity, status, note
                 )
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'OPEN', ?)
                 """, Statement.RETURN_GENERATED_KEYS)) {
            if (bookId == null) {
                statement.setNull(1, Types.BIGINT);
            } else {
                statement.setLong(1, bookId);
            }
            if (isbn == null) {
                statement.setNull(2, Types.VARCHAR);
            } else {
                statement.setString(2, isbn);
            }
            if (title == null) {
                statement.setNull(3, Types.VARCHAR);
            } else {
                statement.setString(3, title);
            }
            if (publisher == null) {
                statement.setNull(4, Types.VARCHAR);
            } else {
                statement.setString(4, publisher);
            }
            if (customerId == null) {
                statement.setNull(5, Types.BIGINT);
            } else {
                statement.setLong(5, customerId);
            }
            if (supplierId == null) {
                statement.setNull(6, Types.BIGINT);
            } else {
                statement.setLong(6, supplierId);
            }
            statement.setString(7, source);
            statement.setInt(8, quantity);
            if (note == null) {
                statement.setNull(9, Types.VARCHAR);
            } else {
                statement.setString(9, note);
            }
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                shortageId = keys.getLong(1);
            }
        }
        return orderedMap(
            "shortageId", shortageId,
            "bookId", bookId,
            "isbn", isbn,
            "title", title,
            "quantity", quantity,
            "source", source,
            "message", bookId == null ? "目录外缺书询价已登记" : "缺书登记已提交"
        );
    }

    public Map<String, Object> adminSummary() throws SQLException {
        try (Connection connection = Database.open()) {
            Map<String, Object> inventory = firstMap(connection, """
                SELECT COUNT(*) AS book_count,
                       COALESCE(SUM(total_on_hand), 0) AS on_hand,
                       COALESCE(SUM(total_reserved), 0) AS reserved,
                       COALESCE(SUM(below_min_stock), 0) AS low_stock
                  FROM v_inventory_availability
                """, resultSet -> orderedMap(
                    "bookCount", resultSet.getInt("book_count"),
                    "onHand", resultSet.getInt("on_hand"),
                    "reserved", resultSet.getInt("reserved"),
                    "lowStock", resultSet.getInt("low_stock")
                ));

            Map<String, Object> orders = firstMap(connection, """
                SELECT COUNT(*) AS order_count,
                       COALESCE(SUM(status = 'CONFIRMED'), 0) AS confirmed,
                       COALESCE(SUM(status = 'PARTIALLY_SHIPPED'), 0) AS partial,
                       COALESCE(SUM(status = 'SHIPPED'), 0) AS shipped,
                       COALESCE(SUM(status = 'COMPLETED'), 0) AS completed
                  FROM sales_order
                """, resultSet -> orderedMap(
                    "orderCount", resultSet.getInt("order_count"),
                    "confirmed", resultSet.getInt("confirmed"),
                    "partial", resultSet.getInt("partial"),
                    "shipped", resultSet.getInt("shipped"),
                    "completed", resultSet.getInt("completed")
                ));

            int openShortages;
            try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COUNT(*) FROM shortage_request WHERE status IN ('OPEN', 'ORDERED')"
            ); ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                openShortages = resultSet.getInt(1);
            }

            return orderedMap(
                "inventory", inventory,
                "orders", orders,
                "openShortages", openShortages
            );
        }
    }

    public Map<String, Object> customerProfile(long customerId) throws SQLException {
        String sql = """
            SELECT c.customer_id, c.login_name, c.display_name, c.email, c.phone,
                   c.credit_level, cp.level_name, cp.discount_rate,
                   cp.allow_credit, cp.credit_limit, c.balance, c.status
              FROM customer AS c
              JOIN credit_policy AS cp
                ON cp.credit_level = c.credit_level
             WHERE c.customer_id = ?
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, customerId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new ApiException(404, "顾客不存在");
                }
                return orderedMap(
                    "customerId", resultSet.getLong("customer_id"),
                    "loginName", resultSet.getString("login_name"),
                    "displayName", resultSet.getString("display_name"),
                    "email", resultSet.getString("email"),
                    "phone", resultSet.getString("phone"),
                    "creditLevel", resultSet.getInt("credit_level"),
                    "levelName", resultSet.getString("level_name"),
                    "discountRate", resultSet.getBigDecimal("discount_rate"),
                    "allowCredit", resultSet.getBoolean("allow_credit"),
                    "creditLimit", resultSet.getBigDecimal("credit_limit"),
                    "balance", resultSet.getBigDecimal("balance"),
                    "status", resultSet.getString("status")
                );
            }
        }
    }

    public Map<String, Object> rechargeCustomer(
        long customerId,
        Map<String, Object> request
    ) throws SQLException {
        Object rawAmount = request.get("amount");
        BigDecimal amount;
        try {
            amount = new BigDecimal(String.valueOf(rawAmount))
                .setScale(2, RoundingMode.UNNECESSARY);
        } catch (RuntimeException exception) {
            throw new ApiException(400, "充值金额无效，最多保留两位小数");
        }
        if (amount.compareTo(BigDecimal.ONE) < 0
            || amount.compareTo(new BigDecimal("100000.00")) > 0) {
            throw new ApiException(400, "单次充值金额需在 1.00 至 100000.00 元之间");
        }

        String idempotencyKey = Json.string(request, "idempotencyKey");
        if (idempotencyKey == null || !idempotencyKey.matches("[A-Za-z0-9_-]{8,40}")) {
            throw new ApiException(400, "充值请求号格式无效");
        }
        String referenceNo = "RECHARGE-" + idempotencyKey;

        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            connection.setAutoCommit(false);
            BigDecimal currentBalance;
            String status;
            try (PreparedStatement statement = connection.prepareStatement("""
                SELECT balance, status
                  FROM customer
                 WHERE customer_id = ?
                 FOR UPDATE
                """)) {
                statement.setLong(1, customerId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new ApiException(404, "顾客账号不存在");
                    }
                    currentBalance = resultSet.getBigDecimal("balance");
                    status = resultSet.getString("status");
                }
            }
            if (!"ACTIVE".equals(status)) {
                throw new ApiException(409, "当前账号不可充值");
            }

            try (PreparedStatement existing = connection.prepareStatement("""
                SELECT customer_id, amount, balance_after
                  FROM account_transaction
                 WHERE reference_no = ?
                """)) {
                existing.setString(1, referenceNo);
                try (ResultSet resultSet = existing.executeQuery()) {
                    if (resultSet.next()) {
                        if (resultSet.getLong("customer_id") != customerId) {
                            throw new ApiException(409, "充值请求号已被其他账号使用");
                        }
                        BigDecimal balanceAfter = resultSet.getBigDecimal("balance_after");
                        connection.commit();
                        committed = true;
                        return orderedMap(
                            "balance", balanceAfter,
                            "amount", resultSet.getBigDecimal("amount"),
                            "referenceNo", referenceNo,
                            "idempotent", true,
                            "message", "充值已成功，无需重复提交"
                        );
                    }
                }
            }

            BigDecimal newBalance = currentBalance.add(amount)
                .setScale(2, RoundingMode.HALF_UP);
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
                VALUES (?, NULL, 'RECHARGE', ?, ?, ?, '顾客在线充值（演示）')
                """)) {
                insert.setLong(1, customerId);
                insert.setBigDecimal(2, amount);
                insert.setBigDecimal(3, newBalance);
                insert.setString(4, referenceNo);
                insert.executeUpdate();
            }

            connection.commit();
            committed = true;
            return orderedMap(
                "balance", newBalance,
                "amount", amount,
                "referenceNo", referenceNo,
                "idempotent", false,
                "message", "充值成功"
            );
        } catch (SQLException | RuntimeException exception) {
            if (!committed) {
                rollbackQuietly(connection);
            }
            throw exception;
        } finally {
            if (!committed) {
                rollbackQuietly(connection);
            }
            connection.setAutoCommit(true);
            connection.close();
        }
    }

    public List<Map<String, Object>> adminCustomers() throws SQLException {
        String sql = """
            SELECT c.customer_id, c.login_name, c.display_name, c.balance,
                   c.credit_level, cp.level_name, c.status
              FROM customer AS c
              JOIN credit_policy AS cp
                ON cp.credit_level = c.credit_level
             ORDER BY c.customer_id
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            return queryMaps(statement, resultSet -> orderedMap(
                "customerId", resultSet.getLong("customer_id"),
                "loginName", resultSet.getString("login_name"),
                "displayName", resultSet.getString("display_name"),
                "balance", resultSet.getBigDecimal("balance"),
                "creditLevel", resultSet.getInt("credit_level"),
                "levelName", resultSet.getString("level_name"),
                "status", resultSet.getString("status")
            ));
        }
    }

    public List<Map<String, Object>> creditPolicies() throws SQLException {
        String sql = """
            SELECT credit_level, level_name, discount_rate, allow_credit, credit_limit
              FROM credit_policy
             ORDER BY credit_level
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            return queryMaps(statement, resultSet -> orderedMap(
                "creditLevel", resultSet.getInt("credit_level"),
                "levelName", resultSet.getString("level_name"),
                "discountRate", resultSet.getBigDecimal("discount_rate"),
                "allowCredit", resultSet.getBoolean("allow_credit"),
                "creditLimit", resultSet.getBigDecimal("credit_limit")
            ));
        }
    }

    public Map<String, Object> rechargeCustomer(
        long customerId,
        Map<String, Object> request
    ) throws SQLException {
        BigDecimal amount = decimalField(request, "amount", "收款金额");
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(400, "收款金额必须大于 0");
        }
        if (amount.scale() > 2) {
            throw new ApiException(400, "收款金额最多保留两位小数");
        }
        String paymentMethod = optionalText(request, "paymentMethod", 20);
        if (paymentMethod == null || paymentMethod.isBlank()) {
            paymentMethod = "CASH";
        }
        if (!List.of("CASH", "CARD", "ONLINE", "TRANSFER").contains(paymentMethod)) {
            throw new ApiException(400, "收款方式无效");
        }
        String referenceNo = optionalText(request, "referenceNo", 64);
        if (referenceNo == null || referenceNo.isBlank()) {
            referenceNo = nextNumber("RCG");
        }
        String note = optionalText(request, "note", 500);
        if (note != null && note.isBlank()) {
            note = null;
        }

        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setAutoCommit(false);
            BigDecimal balance;
            try (PreparedStatement statement = connection.prepareStatement("""
                SELECT balance FROM customer
                 WHERE customer_id = ? AND status = 'ACTIVE'
                 FOR UPDATE
                """)) {
                statement.setLong(1, customerId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new ApiException(404, "顾客不存在或已停用");
                    }
                    balance = resultSet.getBigDecimal(1);
                }
            }
            BigDecimal balanceAfter = balance.add(amount);
            try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE customer SET balance = ? WHERE customer_id = ?
                """)) {
                statement.setBigDecimal(1, balanceAfter);
                statement.setLong(2, customerId);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO account_transaction (
                    customer_id, txn_type, amount, balance_after,
                    reference_no, description
                )
                VALUES (?, 'RECHARGE', ?, ?, ?, ?)
                """)) {
                statement.setLong(1, customerId);
                statement.setBigDecimal(2, amount);
                statement.setBigDecimal(3, balanceAfter);
                statement.setString(4, referenceNo);
                String description = "前台收款（" + paymentMethod + "）";
                if (note != null) {
                    description += "：" + note;
                }
                statement.setString(5, description);
                statement.executeUpdate();
            }
            connection.commit();
            committed = true;
            return orderedMap(
                "customerId", customerId,
                "amount", amount,
                "balanceAfter", balanceAfter,
                "referenceNo", referenceNo,
                "paymentMethod", paymentMethod,
                "message", "收款已入账"
            );
        } catch (SQLException exception) {
            if (exception.getErrorCode() == 1062) {
                throw new ApiException(409, "收款流水号已存在，请更换后重试");
            }
            throw exception;
        } catch (RuntimeException exception) {
            rollbackQuietly(connection);
            throw exception;
        } finally {
            if (!committed) {
                rollbackQuietly(connection);
            }
            connection.close();
        }
    }

    public Map<String, Object> updateCustomerCredit(
        long customerId,
        Map<String, Object> request
    ) throws SQLException {
        int creditLevel = intField(request, "creditLevel", 0, "信用等级", 1, 9);
        try (Connection connection = Database.open()) {
            try (PreparedStatement statement = connection.prepareStatement("""
                SELECT level_name FROM credit_policy WHERE credit_level = ?
                """)) {
                statement.setInt(1, creditLevel);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new ApiException(400, "信用等级不存在");
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE customer SET credit_level = ? WHERE customer_id = ?
                """)) {
                statement.setInt(1, creditLevel);
                statement.setLong(2, customerId);
                if (statement.executeUpdate() == 0) {
                    throw new ApiException(404, "顾客不存在");
                }
            }
        }
        return customerProfile(customerId);
    }

    public List<Map<String, Object>> supplierBooks(long supplierId) throws SQLException {
        String sql = """
            SELECT bs.book_id, b.isbn, b.title, b.price,
                   bs.supplier_book_code, bs.purchase_price,
                   bs.lead_time_days, bs.is_active
              FROM book_supplier AS bs
              JOIN book AS b
                ON b.book_id = bs.book_id
             WHERE bs.supplier_id = ?
             ORDER BY bs.is_active DESC, b.title, b.book_id
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, supplierId);
            return queryMaps(statement, resultSet -> orderedMap(
                "bookId", resultSet.getLong("book_id"),
                "isbn", resultSet.getString("isbn"),
                "title", resultSet.getString("title"),
                "price", resultSet.getBigDecimal("price"),
                "supplierBookCode", resultSet.getString("supplier_book_code"),
                "purchasePrice", resultSet.getBigDecimal("purchase_price"),
                "leadTimeDays", resultSet.getObject("lead_time_days"),
                "isActive", resultSet.getBoolean("is_active")
            ));
        }
    }

    public Map<String, Object> saveSupplierBook(Map<String, Object> request)
        throws SQLException {
        long supplierId = Json.longValue(request, "supplierId");
        long bookId = Json.longValue(request, "bookId");
        String supplierBookCode = optionalText(request, "supplierBookCode", 64);
        if (supplierBookCode != null && supplierBookCode.isBlank()) {
            supplierBookCode = null;
        }
        boolean isActive = booleanField(request, "isActive", true);
        int leadTimeDays = intField(request, "leadTimeDays", 3, "到货天数", 0, 365);
        BigDecimal purchasePrice = optionalDecimal(request, "purchasePrice", "供货价");
        if (purchasePrice != null && purchasePrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new ApiException(400, "供货价不能为负数");
        }
        if (purchasePrice == null) {
            try (Connection connection = Database.open();
                 PreparedStatement statement = connection.prepareStatement("""
                     SELECT price FROM book WHERE book_id = ?
                     """)) {
                statement.setLong(1, bookId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new ApiException(404, "图书不存在");
                    }
                    purchasePrice = resultSet.getBigDecimal(1)
                        .multiply(new BigDecimal("0.68"))
                        .setScale(2, RoundingMode.HALF_UP);
                }
            }
        }
        try (Connection connection = Database.open()) {
            try (PreparedStatement statement = connection.prepareStatement("""
                SELECT supplier_id FROM supplier
                 WHERE supplier_id = ? AND status = 'ACTIVE'
                """)) {
                statement.setLong(1, supplierId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new ApiException(404, "供应商不存在或已停用");
                    }
                }
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO book_supplier (
                    book_id, supplier_id, supplier_book_code,
                    purchase_price, lead_time_days, is_active
                )
                VALUES (?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    supplier_book_code = VALUES(supplier_book_code),
                    purchase_price = VALUES(purchase_price),
                    lead_time_days = VALUES(lead_time_days),
                    is_active = VALUES(is_active)
                """)) {
                statement.setLong(1, bookId);
                statement.setLong(2, supplierId);
                if (supplierBookCode == null) {
                    statement.setNull(3, Types.VARCHAR);
                } else {
                    statement.setString(3, supplierBookCode);
                }
                statement.setBigDecimal(4, purchasePrice);
                statement.setInt(5, leadTimeDays);
                statement.setBoolean(6, isActive);
                statement.executeUpdate();
            }
        }
        return orderedMap(
            "supplierId", supplierId,
            "bookId", bookId,
            "purchasePrice", purchasePrice,
            "leadTimeDays", leadTimeDays,
            "isActive", isActive,
            "message", isActive ? "供货目录已更新" : "供货关系已停用"
        );
    }

    public List<Map<String, Object>> bookSeries() throws SQLException {
        String sql = """
            SELECT series_id, series_code, series_name, description
              FROM book_series
             ORDER BY series_name
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            return queryMaps(statement, resultSet -> orderedMap(
                "seriesId", resultSet.getLong("series_id"),
                "seriesCode", resultSet.getString("series_code"),
                "seriesName", resultSet.getString("series_name"),
                "description", resultSet.getString("description")
            ));
        }
    }

    public List<Map<String, Object>> suppliers() throws SQLException {
        String sql = """
            SELECT supplier_id, supplier_code, supplier_name, contact_name,
                   phone, status
              FROM supplier
             WHERE status = 'ACTIVE'
             ORDER BY supplier_name
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            return queryMaps(statement, resultSet -> orderedMap(
                "supplierId", resultSet.getLong("supplier_id"),
                "supplierCode", resultSet.getString("supplier_code"),
                "supplierName", resultSet.getString("supplier_name"),
                "contactName", resultSet.getString("contact_name"),
                "phone", resultSet.getString("phone"),
                "status", resultSet.getString("status")
            ));
        }
    }

    public List<Map<String, Object>> purchaseOrders() throws SQLException {
        String sql = """
            SELECT po.purchase_no, po.status, po.ordered_at, po.expected_at,
                   po.completed_at, s.supplier_name, poi.book_id, b.title,
                   poi.quantity, poi.received_quantity, poi.unit_cost
              FROM purchase_order AS po
              JOIN supplier AS s
                ON s.supplier_id = po.supplier_id
              JOIN purchase_order_item AS poi
                ON poi.purchase_id = po.purchase_id
              JOIN book AS b
                ON b.book_id = poi.book_id
             ORDER BY po.ordered_at DESC, po.purchase_id DESC, poi.purchase_item_id
             LIMIT 200
            """;
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            return queryMaps(statement, resultSet -> {
                int quantity = resultSet.getInt("quantity");
                int received = resultSet.getInt("received_quantity");
                return orderedMap(
                    "purchaseNo", resultSet.getString("purchase_no"),
                    "status", resultSet.getString("status"),
                    "supplierName", resultSet.getString("supplier_name"),
                    "orderedAt", resultSet.getTimestamp("ordered_at") == null
                        ? null
                        : resultSet.getTimestamp("ordered_at").toLocalDateTime().toString(),
                    "expectedAt", resultSet.getTimestamp("expected_at") == null
                        ? null
                        : resultSet.getTimestamp("expected_at").toLocalDateTime().toString(),
                    "completedAt", resultSet.getTimestamp("completed_at") == null
                        ? null
                        : resultSet.getTimestamp("completed_at").toLocalDateTime().toString(),
                    "bookId", resultSet.getLong("book_id"),
                    "title", resultSet.getString("title"),
                    "quantity", quantity,
                    "receivedQuantity", received,
                    "remainingQuantity", quantity - received,
                    "unitCost", resultSet.getBigDecimal("unit_cost")
                );
            });
        }
    }

    public Map<String, Object> createPurchaseOrder(Map<String, Object> request)
        throws SQLException {
        long supplierId = Json.longValue(request, "supplierId");
        boolean hasShortages = request.get("shortageIds") instanceof List<?>;
        boolean hasItems = request.get("items") instanceof List<?>;
        if (hasShortages == hasItems) {
            throw new ApiException(400, "请选择缺书记录，或提供主动补货明细");
        }
        boolean manual = hasItems;
        List<Long> shortageIds = new ArrayList<>();
        TreeMap<Long, Integer> quantities = new TreeMap<>();
        if (manual) {
            List<Object> rawItems = Json.array(request, "items");
            if (rawItems.isEmpty() || rawItems.size() > 50) {
                throw new ApiException(400, "一次主动补货需包含 1 至 50 种图书");
            }
            for (Object rawItem : rawItems) {
                Map<String, Object> item = Json.object(rawItem);
                long bookId = Json.longValue(item, "bookId");
                long quantityValue = Json.longValue(item, "quantity");
                if (quantityValue <= 0 || quantityValue > 9999) {
                    throw new ApiException(400, "补货数量需在 1 至 9999 之间");
                }
                int merged = quantities.getOrDefault(bookId, 0) + (int) quantityValue;
                if (merged > 9999) {
                    throw new ApiException(400, "同一种图书合并后的补货数量不能超过 9999");
                }
                quantities.put(bookId, merged);
            }
        } else {
            List<Object> rawIds = Json.array(request, "shortageIds");
            if (rawIds.isEmpty() || rawIds.size() > 100) {
                throw new ApiException(400, "请选择 1 至 100 条缺书记录");
            }
            for (Object rawId : rawIds) {
                long id = rawId instanceof Number number
                    ? number.longValue()
                    : Long.parseLong(String.valueOf(rawId));
                if (!shortageIds.contains(id)) {
                    shortageIds.add(id);
                }
            }
        }
        String shortagePlaceholders = manual ? null : placeholders(shortageIds.size());

        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            connection.setAutoCommit(false);

            String supplierName;
            try (PreparedStatement statement = connection.prepareStatement("""
                SELECT supplier_name
                  FROM supplier
                 WHERE supplier_id = ?
                   AND status = 'ACTIVE'
                 FOR SHARE
                """)) {
                statement.setLong(1, supplierId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new ApiException(404, "供应商不存在或已停用");
                    }
                    supplierName = resultSet.getString(1);
                }
            }

            if (!manual) {
                int selectedCount = 0;
                try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT book_id, requested_quantity
                      FROM shortage_request
                     WHERE shortage_id IN (""" + shortagePlaceholders + """
                    )
                       AND status = 'OPEN'
                     ORDER BY shortage_id
                     FOR UPDATE
                    """)) {
                    bindLongs(statement, shortageIds);
                    try (ResultSet resultSet = statement.executeQuery()) {
                        while (resultSet.next()) {
                            selectedCount++;
                            quantities.merge(
                                resultSet.getLong("book_id"),
                                resultSet.getInt("requested_quantity"),
                                Integer::sum
                            );
                        }
                    }
                }
                if (selectedCount != shortageIds.size() || quantities.isEmpty()) {
                    throw new ApiException(409, "部分缺书记录已处理，请刷新后重试");
                }
            }

            Map<Long, BigDecimal> costs = new LinkedHashMap<>();
            String costPlaceholders = placeholders(quantities.size());
            try (PreparedStatement statement = connection.prepareStatement("""
                SELECT b.book_id,
                       COALESCE(bs.purchase_price,
                                ROUND(b.price * 0.68, 2)) AS unit_cost
                  FROM book AS b
                  LEFT JOIN book_supplier AS bs
                    ON bs.book_id = b.book_id
                   AND bs.supplier_id = ?
                 WHERE b.book_id IN (""" + costPlaceholders + """
                )
                 FOR UPDATE
                """)) {
                statement.setLong(1, supplierId);
                int index = 2;
                for (Long bookId : quantities.keySet()) {
                    statement.setLong(index++, bookId);
                }
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        costs.put(
                            resultSet.getLong("book_id"),
                            resultSet.getBigDecimal("unit_cost")
                        );
                    }
                }
            }

            String purchaseNo = nextNumber("PO");
            long purchaseId;
            try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO purchase_order (
                    purchase_no, supplier_id, status,
                    ordered_at, expected_at, note
                )
                VALUES (?, ?, 'ORDERED', CURRENT_TIMESTAMP(6),
                        DATE_ADD(CURRENT_TIMESTAMP(6), INTERVAL 7 DAY),
                        ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
                statement.setString(1, purchaseNo);
                statement.setLong(2, supplierId);
                statement.setString(3, manual ? "员工主动补货" : "由开放缺书记录生成");
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    keys.next();
                    purchaseId = keys.getLong(1);
                }
            }

            for (Map.Entry<Long, Integer> item : quantities.entrySet()) {
                BigDecimal unitCost = costs.get(item.getKey());
                if (unitCost == null) {
                    throw new ApiException(409, "图书采购价格缺失");
                }
                try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO purchase_order_item (
                        purchase_id, book_id, quantity, unit_cost, received_quantity
                    )
                    VALUES (?, ?, ?, ?, 0)
                    """)) {
                    statement.setLong(1, purchaseId);
                    statement.setLong(2, item.getKey());
                    statement.setInt(3, item.getValue());
                    statement.setBigDecimal(4, unitCost);
                    statement.executeUpdate();
                }
            }

            if (!manual) {
                try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE shortage_request
                       SET status = 'ORDERED',
                           purchase_order_id = ?,
                           supplier_id = ?
                     WHERE shortage_id IN (""" + shortagePlaceholders + """
                    )
                       AND status = 'OPEN'
                    """)) {
                    statement.setLong(1, purchaseId);
                    statement.setLong(2, supplierId);
                    int index = 3;
                    for (Long shortageId : shortageIds) {
                        statement.setLong(index++, shortageId);
                    }
                    if (statement.executeUpdate() != shortageIds.size()) {
                        throw new ApiException(409, "缺书状态发生变化，采购单已回滚");
                    }
                }
            }

            connection.commit();
            committed = true;
            return orderedMap(
                "purchaseNo", purchaseNo,
                "supplierName", supplierName,
                "bookCount", quantities.size(),
                "totalQuantity", quantities.values().stream().mapToInt(Integer::intValue).sum(),
                "sourceType", manual ? "MANUAL" : "SHORTAGE",
                "status", "ORDERED"
            );
        } catch (SQLException | RuntimeException exception) {
            rollbackQuietly(connection);
            throw exception;
        } finally {
            if (!committed) {
                rollbackQuietly(connection);
            }
            connection.close();
        }
    }

    public Map<String, Object> receivePurchaseOrder(
        String purchaseNo,
        long staffId,
        Map<String, Object> request
    ) throws SQLException {
        long bookId = Json.longValue(request, "bookId");
        String locationCode = Json.string(request, "locationCode");
        if (locationCode == null || locationCode.isBlank()) {
            locationCode = "MAIN-A";
        }
        int quantity;
        String quantityText = Json.string(request, "quantity");
        if (quantityText == null || quantityText.isBlank()) {
            try (Connection connection = Database.open();
                 PreparedStatement statement = connection.prepareStatement("""
                     SELECT poi.quantity - poi.received_quantity
                       FROM purchase_order AS po
                       JOIN purchase_order_item AS poi
                         ON poi.purchase_id = po.purchase_id
                      WHERE po.purchase_no = ?
                        AND poi.book_id = ?
                     """)) {
                statement.setString(1, purchaseNo);
                statement.setLong(2, bookId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new ApiException(404, "采购明细不存在");
                    }
                    quantity = resultSet.getInt(1);
                }
            }
        } else {
            quantity = Integer.parseInt(quantityText);
        }
        if (quantity <= 0) {
            throw new ApiException(409, "该采购明细已经全部到货");
        }
        String idempotencyKey = Json.string(request, "idempotencyKey");
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            idempotencyKey = "RECEIPT-" + UUID.randomUUID();
        }

        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(
                 "CALL sp_receive_purchase_order_item(?, ?, ?, ?, ?, ?)"
             )) {
            statement.setString(1, purchaseNo);
            statement.setLong(2, bookId);
            statement.setString(3, locationCode);
            statement.setInt(4, quantity);
            statement.setLong(5, staffId);
            statement.setString(6, idempotencyKey);
            statement.execute();
        } catch (SQLException exception) {
            if ("45000".equals(exception.getSQLState())) {
                throw new ApiException(409, exception.getMessage());
            }
            throw exception;
        }
        return orderedMap(
            "purchaseNo", purchaseNo,
            "bookId", bookId,
            "receivedQuantity", quantity,
            "locationCode", locationCode,
            "message", "到货已入库并完成缺货优先分配"
        );
    }

    public long orderCustomerId(String orderNo) throws SQLException {
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(
                 "SELECT customer_id FROM sales_order WHERE order_no = ?"
             )) {
            statement.setString(1, orderNo);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new ApiException(404, "订单不存在");
                }
                return resultSet.getLong(1);
            }
        }
    }

    public Map<String, Object> cancelOrder(
        String orderNo,
        Map<String, Object> request
    ) throws SQLException {
        String reason = Json.string(request, "reason");
        if (reason == null || reason.isBlank()) {
            reason = "顾客取消订单";
        }
        if (reason.length() > 500) {
            throw new ApiException(400, "取消原因不能超过 500 个字符");
        }
        String idempotencyKey = Json.string(request, "idempotencyKey");
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            idempotencyKey = "CANCEL-" + UUID.randomUUID();
        }
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(
                 "CALL sp_cancel_sales_order(?, ?, ?)"
             )) {
            statement.setString(1, orderNo);
            statement.setString(2, idempotencyKey);
            statement.setString(3, reason);
            statement.execute();
        } catch (SQLException exception) {
            if ("45000".equals(exception.getSQLState())) {
                throw new ApiException(409, exception.getMessage());
            }
            throw exception;
        }
        return orderResult(orderNo);
    }

    public Map<String, Object> createOrder(
        long customerId,
        Map<String, Object> request
    ) throws SQLException {
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                return createOrderOnce(customerId, request);
            } catch (SQLException exception) {
                if (!isRetryableTransaction(exception) || attempt == 3) {
                    throw exception;
                }
                sleepBeforeRetry(attempt);
            }
        }
        throw new SQLException("Order transaction retry exhausted");
    }

    private Map<String, Object> createOrderOnce(
        long customerId,
        Map<String, Object> request
    ) throws SQLException {
        long addressId = Json.longValue(request, "addressId");
        List<Object> rawItems = Json.array(request, "items");
        if (rawItems.isEmpty() || rawItems.size() > 30) {
            throw new ApiException(400, "订单必须包含 1 至 30 种图书");
        }

        TreeMap<Long, Integer> requestedItems = new TreeMap<>();
        for (Object rawItem : rawItems) {
            Map<String, Object> item = Json.object(rawItem);
            long bookId = Json.longValue(item, "bookId");
            long quantityLong = Json.longValue(item, "quantity");
            if (quantityLong <= 0 || quantityLong > 99) {
                throw new ApiException(400, "每种图书数量必须在 1 至 99 之间");
            }
            requestedItems.merge(bookId, (int) quantityLong, (left, right) -> {
                int total = left + right;
                if (total > 99) {
                    throw new ApiException(400, "合并后单种图书数量不能超过 99");
                }
                return total;
            });
        }

        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            connection.setAutoCommit(false);

            CustomerAccount customer = lockCustomer(connection, customerId);
            if (!"ACTIVE".equals(customer.status())) {
                throw new ApiException(409, "当前客户账户不可用");
            }
            Address address = lockAddress(connection, customerId, addressId);
            Map<Long, BookRow> books = lockBooks(connection, requestedItems.keySet());
            Map<Long, List<InventoryRow>> inventory = lockInventory(
                connection,
                requestedItems.keySet()
            );

            BigDecimal discountRate = customer.discountRate();
            BigDecimal subtotal = BigDecimal.ZERO;
            BigDecimal payable = BigDecimal.ZERO;
            for (Map.Entry<Long, Integer> entry : requestedItems.entrySet()) {
                BookRow book = books.get(entry.getKey());
                if (book == null) {
                    throw new ApiException(409, "购物车中有图书不存在");
                }
                if (!"ON_SALE".equals(book.status()) && !"PREORDER".equals(book.status())) {
                    throw new ApiException(409, "图书《" + book.title() + "》当前不可销售");
                }
                BigDecimal gross = book.price()
                    .multiply(BigDecimal.valueOf(entry.getValue()));
                BigDecimal lineAmount = gross.multiply(discountRate)
                    .setScale(2, RoundingMode.HALF_UP);
                subtotal = subtotal.add(gross);
                payable = payable.add(lineAmount);
            }
            subtotal = subtotal.setScale(2, RoundingMode.HALF_UP);
            payable = payable.setScale(2, RoundingMode.HALF_UP);
            BigDecimal discountAmount = subtotal.subtract(payable);
            String orderNo = nextNumber("SO");

            long orderId = insertOrder(
                connection,
                orderNo,
                customerId,
                addressId,
                discountRate,
                subtotal,
                discountAmount,
                payable
            );

            int totalQuantity = 0;
            int reservedQuantity = 0;
            int shortageQuantity = 0;
            for (Map.Entry<Long, Integer> entry : requestedItems.entrySet()) {
                long bookId = entry.getKey();
                int quantity = entry.getValue();
                BookRow book = books.get(bookId);
                int remaining = quantity;
                int reservedForItem = 0;
                long orderItemId = insertOrderItem(
                    connection,
                    orderId,
                    bookId,
                    quantity,
                    book.price(),
                    discountRate
                );

                for (InventoryRow row : inventory.getOrDefault(bookId, List.of())) {
                    if (remaining <= 0) {
                        break;
                    }
                    int available = row.onHand() - row.reserved();
                    int reserve = Math.min(remaining, available);
                    if (reserve <= 0) {
                        continue;
                    }
                    reserveInventory(connection, orderItemId, row, reserve);
                    reservedForItem += reserve;
                    remaining -= reserve;
                }

                updateOrderItemReservation(connection, orderItemId, reservedForItem);
                int shortage = quantity - reservedForItem;
                if (shortage > 0) {
                    throw new ApiException(
                        409,
                        "《" + book.title() + "》库存不足，当前最多可购买 "
                            + reservedForItem + " 本"
                    );
                }
                totalQuantity += quantity;
                reservedQuantity += reservedForItem;
            }

            try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE sales_order SET status = 'CONFIRMED' WHERE order_id = ?"
            )) {
                statement.setLong(1, orderId);
                statement.executeUpdate();
            }

            connection.commit();
            committed = true;
            return orderedMap(
                "orderNo", orderNo,
                "customerName", customer.displayName(),
                "address", address.fullAddress(),
                "subtotalAmount", subtotal,
                "discountAmount", discountAmount,
                "payableAmount", payable,
                "paidAmount", BigDecimal.ZERO.setScale(2),
                "totalQuantity", totalQuantity,
                "reservedQuantity", reservedQuantity,
                "shortageQuantity", shortageQuantity,
                "status", "CONFIRMED",
                "paymentStatus", "UNPAID"
            );
        } catch (SQLException | RuntimeException exception) {
            rollbackQuietly(connection);
            throw exception;
        } finally {
            if (!committed) {
                rollbackQuietly(connection);
            }
            connection.close();
        }
    }

    public Map<String, Object> payOrder(
        String orderNo,
        Map<String, Object> request
    ) throws SQLException {
        String method = Json.string(request, "method");
        method = method == null ? "ONLINE" : method.toUpperCase(Locale.ROOT);
        String idempotencyKey = Json.string(request, "idempotencyKey");
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            idempotencyKey = "PAY-" + UUID.randomUUID();
        }

        String existingOrderNo = paymentOrderNo(idempotencyKey);
        if (existingOrderNo != null) {
            if (!existingOrderNo.equals(orderNo)) {
                throw new ApiException(409, "该幂等键已用于其他订单");
            }
            return orderResult(orderNo);
        }

        BigDecimal remaining = orderRemainingAmount(orderNo);
        String amountText = Json.string(request, "amount");
        BigDecimal amount = amountText == null || amountText.isBlank()
            ? remaining
            : new BigDecimal(amountText).setScale(2, RoundingMode.HALF_UP);
        String referenceNo = "ACCT-" + UUID.randomUUID();

        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement(
                 "CALL sp_record_payment(?, ?, ?, ?, ?)"
             )) {
            statement.setString(1, orderNo);
            statement.setBigDecimal(2, amount);
            statement.setString(3, method);
            statement.setString(4, idempotencyKey);
            statement.setString(5, referenceNo);
            statement.execute();
        } catch (SQLException exception) {
            if ("45000".equals(exception.getSQLState())) {
                String message = exception.getMessage();
                if (message != null && message.contains("Credit limit exceeded")) {
                    message = "账户余额不足，请先充值，或由管理员调整信用额度";
                } else if (message != null
                    && message.contains("Payment exceeds remaining payable amount")) {
                    message = "付款金额超过订单剩余应付金额";
                } else if (message != null
                    && message.contains("Cancelled order cannot be paid")) {
                    message = "已取消订单不能付款";
                }
                throw new ApiException(409, message);
            }
            throw exception;
        }

        return orderResult(orderNo);
    }

    private String paymentOrderNo(String idempotencyKey) throws SQLException {
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement("""
                 SELECT so.order_no
                   FROM payment AS p
                   JOIN sales_order AS so
                     ON so.order_id = p.order_id
                  WHERE p.idempotency_key = ?
                 """)) {
            statement.setString(1, idempotencyKey);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? resultSet.getString(1) : null;
            }
        }
    }

    public Map<String, Object> shipOrder(String orderNo) throws SQLException {
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                return shipOrderOnce(orderNo);
            } catch (SQLException exception) {
                if (!isRetryableTransaction(exception) || attempt == 3) {
                    throw exception;
                }
                sleepBeforeRetry(attempt);
            }
        }
        throw new SQLException("Shipment transaction retry exhausted");
    }

    private Map<String, Object> shipOrderOnce(String orderNo) throws SQLException {
        Connection connection = Database.open();
        boolean committed = false;
        try {
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            connection.setAutoCommit(false);

            long customerId = findOrderCustomer(connection, orderNo);
            CustomerAccount customer = lockCustomer(connection, customerId);
            OrderHeader order = lockOrder(connection, orderNo, customerId);
            if ("CANCELLED".equals(order.status()) || "COMPLETED".equals(order.status())) {
                throw new ApiException(409, "当前订单状态不能发货");
            }

            List<OrderItemRow> items = lockOrderItems(connection, order.orderId());
            List<OrderItemRow> shippable = items.stream()
                .filter(item -> item.reservedQuantity() > 0)
                .toList();
            if (shippable.isEmpty()) {
                throw new ApiException(409, "订单没有已预留库存，暂不能发货");
            }

            BigDecimal due = order.payableAmount().subtract(order.paidAmount());
            if (due.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal newBalance = customer.balance().subtract(due);
                if (!customer.allowCredit()
                    || (customer.creditLimit() != null
                        && newBalance.compareTo(customer.creditLimit().negate()) < 0)) {
                    throw new ApiException(409, "订单未付款且客户信用额度不足");
                }
                chargeAccountAtShipment(
                    connection,
                    customerId,
                    order.orderId(),
                    orderNo,
                    due,
                    newBalance
                );
            }

            Address address = loadOrderAddress(connection, order.addressId());
            String shipmentNo = nextNumber("SH");
            long shipmentId = insertShipment(connection, order, shipNumber(shipmentNo), address);
            int shippedThisTime = 0;

            for (OrderItemRow item : shippable) {
                List<ReservationRow> reservations = lockReservations(
                    connection,
                    item.orderItemId()
                );
                int reservationTotal = reservations.stream()
                    .mapToInt(ReservationRow::quantity)
                    .sum();
                int toShip = Math.min(item.reservedQuantity(), reservationTotal);
                if (toShip <= 0) {
                    continue;
                }

                insertShipmentItem(connection, shipmentId, item.orderItemId(), toShip);
                int remaining = toShip;
                for (ReservationRow reservation : reservations) {
                    if (remaining <= 0) {
                        break;
                    }
                    int consumed = Math.min(remaining, reservation.quantity());
                    consumeInventory(
                        connection,
                        item.orderItemId(),
                        reservation,
                        consumed,
                        shipmentId
                    );
                    remaining -= consumed;
                }
                if (remaining > 0) {
                    throw new ApiException(409, "预留库存记录与订单明细不一致");
                }

                try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE sales_order_item
                       SET reserved_quantity = reserved_quantity - ?,
                           shipped_quantity = shipped_quantity + ?
                     WHERE order_item_id = ?
                    """)) {
                    statement.setInt(1, toShip);
                    statement.setInt(2, toShip);
                    statement.setLong(3, item.orderItemId());
                    statement.executeUpdate();
                }
                shippedThisTime += toShip;
            }

            if (shippedThisTime <= 0) {
                throw new ApiException(409, "没有可发货的预留库存");
            }

            int totalOrdered = items.stream().mapToInt(OrderItemRow::quantity).sum();
            int totalShippedBefore = items.stream()
                .mapToInt(OrderItemRow::shippedQuantity)
                .sum();
            String newStatus = totalShippedBefore + shippedThisTime >= totalOrdered
                ? "SHIPPED"
                : "PARTIALLY_SHIPPED";
            try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE sales_order SET status = ? WHERE order_id = ?"
            )) {
                statement.setString(1, newStatus);
                statement.setLong(2, order.orderId());
                statement.executeUpdate();
            }

            connection.commit();
            committed = true;
            Map<String, Object> result = orderResult(orderNo);
            result.put("shipmentNo", shipNumber(shipmentNo));
            result.put("shippedThisTime", shippedThisTime);
            result.put("message", "已完成本批发货");
            return result;
        } catch (SQLException | RuntimeException exception) {
            rollbackQuietly(connection);
            throw exception;
        } finally {
            if (!committed) {
                rollbackQuietly(connection);
            }
            connection.close();
        }
    }

    private List<Map<String, Object>> listOrders(Long customerId, int limit)
        throws SQLException {
        boolean filtered = customerId != null;
        String orderSql = """
            SELECT so.order_id, so.order_no, so.customer_id, c.display_name,
                   so.status, so.payment_status, so.subtotal_amount,
                   so.discount_amount, so.payable_amount, so.paid_amount,
                   so.ordered_at
              FROM sales_order AS so
              JOIN customer AS c
                ON c.customer_id = so.customer_id
            """ + (filtered ? " WHERE so.customer_id = ? " : "")
            + " ORDER BY so.ordered_at DESC LIMIT ?";
        try (Connection connection = Database.open()) {
            List<Map<String, Object>> orders = new ArrayList<>();
            Map<Long, Map<String, Object>> byId = new LinkedHashMap<>();
            List<Long> orderIds = new ArrayList<>();

            try (PreparedStatement statement = connection.prepareStatement(orderSql)) {
                int index = 1;
                if (filtered) {
                    statement.setLong(index++, customerId);
                }
                statement.setInt(index, limit);
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        long orderId = resultSet.getLong("order_id");
                        Map<String, Object> order = new LinkedHashMap<>();
                        order.put("orderId", orderId);
                        order.put("orderNo", resultSet.getString("order_no"));
                        order.put("customerId", resultSet.getLong("customer_id"));
                        order.put("customerName", resultSet.getString("display_name"));
                        order.put("status", resultSet.getString("status"));
                        order.put("paymentStatus", resultSet.getString("payment_status"));
                        order.put("subtotalAmount", resultSet.getBigDecimal("subtotal_amount"));
                        order.put("discountAmount", resultSet.getBigDecimal("discount_amount"));
                        order.put("payableAmount", resultSet.getBigDecimal("payable_amount"));
                        order.put("paidAmount", resultSet.getBigDecimal("paid_amount"));
                        order.put("orderedAt", resultSet.getTimestamp("ordered_at")
                            .toLocalDateTime().toString());
                        order.put("items", new ArrayList<Map<String, Object>>());
                        order.put("shipments", new ArrayList<Map<String, Object>>());
                        orders.add(order);
                        byId.put(orderId, order);
                        orderIds.add(orderId);
                    }
                }
            }

            if (orderIds.isEmpty()) {
                return orders;
            }

            String inOrderIds = placeholders(orderIds.size());
            String itemSql = """
                SELECT soi.order_id, soi.order_item_id, soi.book_id, b.title,
                       soi.quantity, soi.unit_price, soi.discount_rate,
                       soi.line_amount, soi.reserved_quantity, soi.shipped_quantity
                  FROM sales_order_item AS soi
                  JOIN book AS b
                    ON b.book_id = soi.book_id
                 WHERE soi.order_id IN (""" + inOrderIds + """
                )
                 ORDER BY soi.order_id DESC, soi.order_item_id
                """;
            try (PreparedStatement statement = connection.prepareStatement(itemSql)) {
                bindLongs(statement, orderIds);
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        Map<String, Object> order = byId.get(resultSet.getLong("order_id"));
                        if (order == null) {
                            continue;
                        }
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("orderItemId", resultSet.getLong("order_item_id"));
                        item.put("bookId", resultSet.getLong("book_id"));
                        item.put("title", resultSet.getString("title"));
                        item.put("quantity", resultSet.getInt("quantity"));
                        item.put("unitPrice", resultSet.getBigDecimal("unit_price"));
                        item.put("discountRate", resultSet.getBigDecimal("discount_rate"));
                        item.put("lineAmount", resultSet.getBigDecimal("line_amount"));
                        item.put("reservedQuantity", resultSet.getInt("reserved_quantity"));
                        item.put("shippedQuantity", resultSet.getInt("shipped_quantity"));
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> items =
                            (List<Map<String, Object>>) order.get("items");
                        items.add(item);
                    }
                }
            }

            String shipmentSql = """
                SELECT shipment_id, order_id, shipment_no, status,
                       carrier, tracking_number, shipped_at
                  FROM shipment
                 WHERE order_id IN (""" + inOrderIds + """
                )
                 ORDER BY shipment_id DESC
                """;
            try (PreparedStatement statement = connection.prepareStatement(shipmentSql)) {
                bindLongs(statement, orderIds);
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        Map<String, Object> order = byId.get(resultSet.getLong("order_id"));
                        if (order == null) {
                            continue;
                        }
                        Map<String, Object> shipment = new LinkedHashMap<>();
                        shipment.put("shipmentId", resultSet.getLong("shipment_id"));
                        shipment.put("shipmentNo", resultSet.getString("shipment_no"));
                        shipment.put("status", resultSet.getString("status"));
                        shipment.put("carrier", resultSet.getString("carrier"));
                        shipment.put("trackingNumber", resultSet.getString("tracking_number"));
                        var shippedAt = resultSet.getTimestamp("shipped_at");
                        shipment.put("shippedAt", shippedAt == null
                            ? null
                            : shippedAt.toLocalDateTime().toString());
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> shipments =
                            (List<Map<String, Object>>) order.get("shipments");
                        shipments.add(shipment);
                    }
                }
            }
            return orders;
        }
    }

    private CustomerAccount lockCustomer(Connection connection, long customerId)
        throws SQLException {
        String sql = """
            SELECT c.customer_id, c.display_name, c.balance, c.status,
                   c.credit_level, cp.discount_rate, cp.allow_credit,
                   cp.credit_limit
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
                    throw new ApiException(404, "客户不存在");
                }
                return new CustomerAccount(
                    resultSet.getLong("customer_id"),
                    resultSet.getString("display_name"),
                    resultSet.getBigDecimal("balance"),
                    resultSet.getString("status"),
                    resultSet.getInt("credit_level"),
                    resultSet.getBigDecimal("discount_rate"),
                    resultSet.getBoolean("allow_credit"),
                    resultSet.getBigDecimal("credit_limit")
                );
            }
        }
    }

    private Address lockAddress(Connection connection, long customerId, long addressId)
        throws SQLException {
        String sql = """
            SELECT address_id, receiver_name, receiver_phone, province,
                   city, district, address_line
              FROM customer_address
             WHERE address_id = ?
               AND customer_id = ?
               AND is_active = TRUE
             FOR SHARE
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, addressId);
            statement.setLong(2, customerId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new ApiException(409, "收货地址不存在或不属于当前客户");
                }
                return readAddress(resultSet);
            }
        }
    }

    private Map<Long, BookRow> lockBooks(Connection connection, Iterable<Long> bookIds)
        throws SQLException {
        List<Long> ids = new ArrayList<>();
        bookIds.forEach(ids::add);
        Collections.sort(ids);
        String sql = "SELECT book_id, title, price, status FROM book WHERE book_id IN ("
            + placeholders(ids.size()) + ") ORDER BY book_id FOR UPDATE";
        Map<Long, BookRow> books = new LinkedHashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindLongs(statement, ids);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    books.put(resultSet.getLong("book_id"), new BookRow(
                        resultSet.getLong("book_id"),
                        resultSet.getString("title"),
                        resultSet.getBigDecimal("price"),
                        resultSet.getString("status")
                    ));
                }
            }
        }
        return books;
    }

    private Map<Long, List<InventoryRow>> lockInventory(
        Connection connection,
        Iterable<Long> bookIds
    ) throws SQLException {
        List<Long> ids = new ArrayList<>();
        bookIds.forEach(ids::add);
        Collections.sort(ids);
        String sql = """
            SELECT book_id, location_id, quantity_on_hand, quantity_reserved
              FROM inventory
             WHERE book_id IN (""" + placeholders(ids.size()) + """
            )
             ORDER BY book_id, location_id
             FOR UPDATE
            """;
        Map<Long, List<InventoryRow>> rows = new LinkedHashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindLongs(statement, ids);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    InventoryRow row = new InventoryRow(
                        resultSet.getLong("book_id"),
                        resultSet.getLong("location_id"),
                        resultSet.getInt("quantity_on_hand"),
                        resultSet.getInt("quantity_reserved")
                    );
                    rows.computeIfAbsent(row.bookId(), ignored -> new ArrayList<>()).add(row);
                }
            }
        }
        return rows;
    }

    private long insertOrder(
        Connection connection,
        String orderNo,
        long customerId,
        long addressId,
        BigDecimal discountRate,
        BigDecimal subtotal,
        BigDecimal discount,
        BigDecimal payable
    ) throws SQLException {
        String sql = """
            INSERT INTO sales_order (
                order_no, customer_id, shipping_address_id, status,
                payment_status, discount_rate, subtotal_amount,
                discount_amount, payable_amount, paid_amount
            )
            VALUES (?, ?, ?, 'CREATED', 'UNPAID', ?, ?, ?, ?, 0)
            """;
        try (PreparedStatement statement = connection.prepareStatement(
            sql,
            Statement.RETURN_GENERATED_KEYS
        )) {
            statement.setString(1, orderNo);
            statement.setLong(2, customerId);
            statement.setLong(3, addressId);
            statement.setBigDecimal(4, discountRate);
            statement.setBigDecimal(5, subtotal);
            statement.setBigDecimal(6, discount);
            statement.setBigDecimal(7, payable);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private long insertOrderItem(
        Connection connection,
        long orderId,
        long bookId,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal discountRate
    ) throws SQLException {
        BigDecimal lineAmount = unitPrice.multiply(BigDecimal.valueOf(quantity))
            .multiply(discountRate)
            .setScale(2, RoundingMode.HALF_UP);
        String sql = """
            INSERT INTO sales_order_item (
                order_id, book_id, quantity, unit_price, discount_rate,
                line_amount, reserved_quantity, shipped_quantity
            )
            VALUES (?, ?, ?, ?, ?, ?, 0, 0)
            """;
        try (PreparedStatement statement = connection.prepareStatement(
            sql,
            Statement.RETURN_GENERATED_KEYS
        )) {
            statement.setLong(1, orderId);
            statement.setLong(2, bookId);
            statement.setInt(3, quantity);
            statement.setBigDecimal(4, unitPrice);
            statement.setBigDecimal(5, discountRate);
            statement.setBigDecimal(6, lineAmount);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private void reserveInventory(
        Connection connection,
        long orderItemId,
        InventoryRow row,
        int reserve
    ) throws SQLException {
        try (PreparedStatement update = connection.prepareStatement("""
            UPDATE inventory
               SET quantity_reserved = quantity_reserved + ?
             WHERE book_id = ?
               AND location_id = ?
               AND quantity_reserved + ? <= quantity_on_hand
            """)) {
            update.setInt(1, reserve);
            update.setLong(2, row.bookId());
            update.setLong(3, row.locationId());
            update.setInt(4, reserve);
            if (update.executeUpdate() != 1) {
                throw new ApiException(409, "库存预留失败，请刷新后重试");
            }
        }

        try (PreparedStatement insert = connection.prepareStatement("""
            INSERT INTO inventory_reservation (
                order_item_id, book_id, location_id, quantity, status
            )
            VALUES (?, ?, ?, ?, 'ACTIVE')
            """)) {
            insert.setLong(1, orderItemId);
            insert.setLong(2, row.bookId());
            insert.setLong(3, row.locationId());
            insert.setInt(4, reserve);
            insert.executeUpdate();
        }
    }

    private void updateOrderItemReservation(
        Connection connection,
        long orderItemId,
        int reserved
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "UPDATE sales_order_item SET reserved_quantity = ? WHERE order_item_id = ?"
        )) {
            statement.setInt(1, reserved);
            statement.setLong(2, orderItemId);
            statement.executeUpdate();
        }
    }

    private void insertShortage(
        Connection connection,
        long bookId,
        long customerId,
        long orderItemId,
        int quantity
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
            INSERT INTO shortage_request (
                book_id, customer_id, order_item_id, source,
                requested_quantity, allocated_quantity, status, note
            )
            VALUES (?, ?, ?, 'BACKORDER', ?, 0, 'OPEN', '顾客下单时库存不足')
            """)) {
            statement.setLong(1, bookId);
            statement.setLong(2, customerId);
            statement.setLong(3, orderItemId);
            statement.setInt(4, quantity);
            statement.executeUpdate();
        }
    }

    private BigDecimal orderRemainingAmount(String orderNo) throws SQLException {
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement("""
                 SELECT payable_amount - paid_amount
                   FROM sales_order
                  WHERE order_no = ?
                 """)) {
            statement.setString(1, orderNo);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new ApiException(404, "订单不存在");
                }
                BigDecimal remaining = resultSet.getBigDecimal(1);
                if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                    throw new ApiException(409, "订单已支付完成");
                }
                return remaining.setScale(2, RoundingMode.HALF_UP);
            }
        }
    }

    private Map<String, Object> orderResult(String orderNo) throws SQLException {
        try (Connection connection = Database.open();
             PreparedStatement statement = connection.prepareStatement("""
                 SELECT so.order_no, so.status, so.payment_status,
                        so.subtotal_amount, so.discount_amount,
                        so.payable_amount, so.paid_amount,
                        c.display_name, c.balance
                   FROM sales_order AS so
                   JOIN customer AS c
                     ON c.customer_id = so.customer_id
                  WHERE so.order_no = ?
                 """)) {
            statement.setString(1, orderNo);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new ApiException(404, "订单不存在");
                }
                return orderedMap(
                    "orderNo", resultSet.getString("order_no"),
                    "customerName", resultSet.getString("display_name"),
                    "status", resultSet.getString("status"),
                    "paymentStatus", resultSet.getString("payment_status"),
                    "subtotalAmount", resultSet.getBigDecimal("subtotal_amount"),
                    "discountAmount", resultSet.getBigDecimal("discount_amount"),
                    "payableAmount", resultSet.getBigDecimal("payable_amount"),
                    "paidAmount", resultSet.getBigDecimal("paid_amount"),
                    "customerBalance", resultSet.getBigDecimal("balance")
                );
            }
        }
    }

    private long findOrderCustomer(Connection connection, String orderNo)
        throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "SELECT customer_id FROM sales_order WHERE order_no = ?"
        )) {
            statement.setString(1, orderNo);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new ApiException(404, "订单不存在");
                }
                return resultSet.getLong(1);
            }
        }
    }

    private OrderHeader lockOrder(Connection connection, String orderNo, long customerId)
        throws SQLException {
        String sql = """
            SELECT order_id, order_no, status, payable_amount, paid_amount,
                   shipping_address_id
              FROM sales_order
             WHERE order_no = ?
               AND customer_id = ?
             FOR UPDATE
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, orderNo);
            statement.setLong(2, customerId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new ApiException(404, "订单不存在");
                }
                return new OrderHeader(
                    resultSet.getLong("order_id"),
                    resultSet.getString("order_no"),
                    resultSet.getString("status"),
                    resultSet.getBigDecimal("payable_amount"),
                    resultSet.getBigDecimal("paid_amount"),
                    resultSet.getLong("shipping_address_id")
                );
            }
        }
    }

    private List<OrderItemRow> lockOrderItems(Connection connection, long orderId)
        throws SQLException {
        String sql = """
            SELECT order_item_id, book_id, quantity, reserved_quantity,
                   shipped_quantity
              FROM sales_order_item
             WHERE order_id = ?
             ORDER BY order_item_id
             FOR UPDATE
            """;
        List<OrderItemRow> items = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, orderId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    items.add(new OrderItemRow(
                        resultSet.getLong("order_item_id"),
                        resultSet.getLong("book_id"),
                        resultSet.getInt("quantity"),
                        resultSet.getInt("reserved_quantity"),
                        resultSet.getInt("shipped_quantity")
                    ));
                }
            }
        }
        return items;
    }

    private void chargeAccountAtShipment(
        Connection connection,
        long customerId,
        long orderId,
        String orderNo,
        BigDecimal amount,
        BigDecimal newBalance
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "UPDATE customer SET balance = ? WHERE customer_id = ?"
        )) {
            statement.setBigDecimal(1, newBalance);
            statement.setLong(2, customerId);
            statement.executeUpdate();
        }

        String paymentKey = "SHIP-" + UUID.randomUUID();
        try (PreparedStatement statement = connection.prepareStatement("""
            INSERT INTO payment (
                order_id, idempotency_key, amount, method,
                status, paid_at
            )
            VALUES (?, ?, ?, 'ACCOUNT', 'SUCCEEDED', CURRENT_TIMESTAMP(6))
            """)) {
            statement.setLong(1, orderId);
            statement.setString(2, paymentKey);
            statement.setBigDecimal(3, amount);
            statement.executeUpdate();
        }

        try (PreparedStatement statement = connection.prepareStatement("""
            INSERT INTO account_transaction (
                customer_id, order_id, txn_type, amount,
                balance_after, reference_no, description
            )
            VALUES (?, ?, 'PAYMENT', ?, ?, ?, ?)
            """)) {
            statement.setLong(1, customerId);
            statement.setLong(2, orderId);
            statement.setBigDecimal(3, amount.negate());
            statement.setBigDecimal(4, newBalance);
            statement.setString(5, "ACCT-SHIP-" + UUID.randomUUID());
            statement.setString(6, "发货时信用结算 " + orderNo);
            statement.executeUpdate();
        }

        try (PreparedStatement statement = connection.prepareStatement("""
            UPDATE sales_order
               SET paid_amount = payable_amount,
                   payment_status = 'PAID'
             WHERE order_id = ?
            """)) {
            statement.setLong(1, orderId);
            statement.executeUpdate();
        }
    }

    private Address loadOrderAddress(Connection connection, long addressId)
        throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
            SELECT address_id, receiver_name, receiver_phone, province,
                   city, district, address_line
              FROM customer_address
             WHERE address_id = ?
            """)) {
            statement.setLong(1, addressId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new ApiException(409, "订单收货地址不存在");
                }
                return readAddress(resultSet);
            }
        }
    }

    private Address readAddress(ResultSet resultSet) throws SQLException {
        String district = resultSet.getString("district");
        String fullAddress = resultSet.getString("province")
            + resultSet.getString("city")
            + (district == null ? "" : district)
            + resultSet.getString("address_line");
        return new Address(
            resultSet.getLong("address_id"),
            resultSet.getString("receiver_name"),
            resultSet.getString("receiver_phone"),
            fullAddress
        );
    }

    private long insertShipment(
        Connection connection,
        OrderHeader order,
        String shipmentNo,
        Address address
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
            INSERT INTO shipment (
                order_id, shipment_no, receiver_name, receiver_phone,
                full_address, carrier, tracking_number, status, shipped_at
            )
            VALUES (?, ?, ?, ?, ?, '课程演示物流', ?, 'SHIPPED', CURRENT_TIMESTAMP(6))
            """, Statement.RETURN_GENERATED_KEYS)) {
            statement.setLong(1, order.orderId());
            statement.setString(2, shipmentNo);
            statement.setString(3, address.receiverName());
            statement.setString(4, address.receiverPhone());
            statement.setString(5, address.fullAddress());
            statement.setString(6, "DEMO-" + shipmentNo);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private void insertShipmentItem(
        Connection connection,
        long shipmentId,
        long orderItemId,
        int quantity
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
            INSERT INTO shipment_item (shipment_id, order_item_id, quantity)
            VALUES (?, ?, ?)
            """)) {
            statement.setLong(1, shipmentId);
            statement.setLong(2, orderItemId);
            statement.setInt(3, quantity);
            statement.executeUpdate();
        }
    }

    private List<ReservationRow> lockReservations(Connection connection, long orderItemId)
        throws SQLException {
        String sql = """
            SELECT reservation_id, location_id, quantity
              FROM inventory_reservation
             WHERE order_item_id = ?
               AND status = 'ACTIVE'
               AND quantity > 0
             ORDER BY location_id
             FOR UPDATE
            """;
        List<ReservationRow> rows = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, orderItemId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    rows.add(new ReservationRow(
                        resultSet.getLong("reservation_id"),
                        resultSet.getLong("location_id"),
                        resultSet.getInt("quantity")
                    ));
                }
            }
        }
        return rows;
    }

    private void consumeInventory(
        Connection connection,
        long orderItemId,
        ReservationRow reservation,
        int consumed,
        long shipmentId
    ) throws SQLException {
        long bookId;
        try (PreparedStatement statement = connection.prepareStatement("""
            SELECT book_id FROM sales_order_item WHERE order_item_id = ?
            """)) {
            statement.setLong(1, orderItemId);
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                bookId = resultSet.getLong(1);
            }
        }

        try (PreparedStatement statement = connection.prepareStatement("""
            UPDATE inventory
               SET quantity_on_hand = quantity_on_hand - ?,
                   quantity_reserved = quantity_reserved - ?
             WHERE book_id = ?
               AND location_id = ?
               AND quantity_on_hand >= ?
               AND quantity_reserved >= ?
            """)) {
            statement.setInt(1, consumed);
            statement.setInt(2, consumed);
            statement.setLong(3, bookId);
            statement.setLong(4, reservation.locationId());
            statement.setInt(5, consumed);
            statement.setInt(6, consumed);
            if (statement.executeUpdate() != 1) {
                throw new ApiException(409, "库存与预留数据不一致，发货已回滚");
            }
        }

        int reservationRemaining = reservation.quantity() - consumed;
        try (PreparedStatement statement = connection.prepareStatement("""
            UPDATE inventory_reservation
               SET quantity = ?,
                   status = ?
             WHERE reservation_id = ?
            """)) {
            statement.setInt(1, reservationRemaining);
            statement.setString(2, reservationRemaining == 0 ? "CONSUMED" : "ACTIVE");
            statement.setLong(3, reservation.reservationId());
            statement.executeUpdate();
        }

        try (PreparedStatement statement = connection.prepareStatement("""
            INSERT INTO inventory_movement (
                book_id, location_id, movement_type, quantity_change,
                reference_type, reference_id, note
            )
            VALUES (?, ?, 'SALE_OUT', ?, 'SHIPMENT', ?, '订单发货出库')
            """)) {
            statement.setLong(1, bookId);
            statement.setLong(2, reservation.locationId());
            statement.setInt(3, -consumed);
            statement.setLong(4, shipmentId);
            statement.executeUpdate();
        }
    }

    private long ensurePublisher(Connection connection, String publisherName)
        throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "SELECT publisher_id FROM publisher WHERE publisher_name = ? ORDER BY publisher_id LIMIT 1"
        )) {
            statement.setString(1, publisherName);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getLong(1);
                }
            }
        }
        try (PreparedStatement statement = connection.prepareStatement("""
            INSERT INTO publisher (publisher_code, publisher_name)
            VALUES (?, ?)
            """, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, "PUB-" + nextNumber(""));
            statement.setString(2, publisherName);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        } catch (SQLException exception) {
            if (exception.getErrorCode() != 1062) {
                throw exception;
            }
            try (PreparedStatement statement = connection.prepareStatement(
                "SELECT publisher_id FROM publisher WHERE publisher_name = ? ORDER BY publisher_id LIMIT 1"
            )) {
                statement.setString(1, publisherName);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (resultSet.next()) {
                        return resultSet.getLong(1);
                    }
                }
            }
            throw exception;
        }
    }

    private long ensureSeries(Connection connection, String seriesName)
        throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
            SELECT series_id FROM book_series
             WHERE series_name = ? ORDER BY series_id LIMIT 1
            """)) {
            statement.setString(1, seriesName);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getLong(1);
                }
            }
        }
        try (PreparedStatement statement = connection.prepareStatement("""
            INSERT INTO book_series (series_code, series_name)
            VALUES (?, ?)
            """, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, "SER-" + nextNumber(""));
            statement.setString(2, seriesName);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        } catch (SQLException exception) {
            if (exception.getErrorCode() != 1062) {
                throw exception;
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                SELECT series_id FROM book_series
                 WHERE series_name = ? ORDER BY series_id LIMIT 1
                """)) {
                statement.setString(1, seriesName);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (resultSet.next()) {
                        return resultSet.getLong(1);
                    }
                }
            }
            throw exception;
        }
    }

    private long ensureAuthor(Connection connection, String authorName)
        throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "SELECT author_id FROM author WHERE author_name = ? ORDER BY author_id LIMIT 1"
        )) {
            statement.setString(1, authorName);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getLong(1);
                }
            }
        }
        try (PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO author (author_name) VALUES (?)",
            Statement.RETURN_GENERATED_KEYS
        )) {
            statement.setString(1, authorName);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private long ensureKeyword(Connection connection, String keywordText)
        throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "SELECT keyword_id FROM keyword WHERE keyword_text = ?"
        )) {
            statement.setString(1, keywordText);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getLong(1);
                }
            }
        }
        try (PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO keyword (keyword_text) VALUES (?)",
            Statement.RETURN_GENERATED_KEYS
        )) {
            statement.setString(1, keywordText);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        } catch (SQLException exception) {
            if (exception.getErrorCode() != 1062) {
                throw exception;
            }
            try (PreparedStatement statement = connection.prepareStatement(
                "SELECT keyword_id FROM keyword WHERE keyword_text = ?"
            )) {
                statement.setString(1, keywordText);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (resultSet.next()) {
                        return resultSet.getLong(1);
                    }
                }
            }
            throw exception;
        }
    }

    private long ensureLocation(Connection connection, String locationCode)
        throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "SELECT location_id FROM inventory_location WHERE location_code = ?"
        )) {
            statement.setString(1, locationCode);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getLong(1);
                }
            }
        }
        try (PreparedStatement statement = connection.prepareStatement("""
            INSERT INTO inventory_location (location_code, location_name, is_active)
            VALUES (?, ?, TRUE)
            """, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, locationCode);
            statement.setString(2, locationCode);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    private static Long optionalLong(
        Map<String, Object> request,
        String key
    ) {
        Object raw = request.get(key);
        if (raw == null || raw.toString().isBlank()) {
            return null;
        }
        try {
            return raw instanceof Number number
                ? number.longValue()
                : Long.parseLong(raw.toString().trim());
        } catch (NumberFormatException exception) {
            throw new ApiException(400, "字段 " + key + " 必须是整数");
        }
    }

    private static BigDecimal optionalDecimal(
        Map<String, Object> request,
        String key,
        String label
    ) {
        String value = optionalText(request, key, 20);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            BigDecimal decimal = new BigDecimal(value);
            if (decimal.scale() > 2) {
                throw new ApiException(400, label + "最多保留两位小数");
            }
            return decimal;
        } catch (NumberFormatException exception) {
            throw new ApiException(400, label + "必须是数字");
        }
    }

    private static boolean booleanField(
        Map<String, Object> request,
        String key,
        boolean defaultValue
    ) {
        Object raw = request.get(key);
        if (raw == null || raw.toString().isBlank()) {
            return defaultValue;
        }
        if (raw instanceof Boolean value) {
            return value;
        }
        if (raw instanceof Number number) {
            return number.intValue() != 0;
        }
        String value = raw.toString().trim().toLowerCase(Locale.ROOT);
        if (List.of("true", "1", "yes", "on").contains(value)) {
            return true;
        }
        if (List.of("false", "0", "no", "off").contains(value)) {
            return false;
        }
        throw new ApiException(400, "字段 " + key + " 必须是布尔值");
    }

    private static String requiredText(
        Map<String, Object> request,
        String key,
        int maxLength,
        String label
    ) {
        String value = optionalText(request, key, maxLength);
        if (value == null || value.isBlank()) {
            throw new ApiException(400, label + "不能为空");
        }
        return value;
    }

    private static String optionalText(
        Map<String, Object> request,
        String key,
        int maxLength
    ) {
        Object raw = request.get(key);
        if (raw == null) {
            return null;
        }
        String value = raw.toString().trim();
        if (value.length() > maxLength) {
            throw new ApiException(400, "字段 " + key + " 超出长度限制");
        }
        return value;
    }

    private static BigDecimal decimalField(
        Map<String, Object> request,
        String key,
        String label
    ) {
        String value = optionalText(request, key, 20);
        if (value == null || value.isBlank()) {
            throw new ApiException(400, label + "不能为空");
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException exception) {
            throw new ApiException(400, label + "必须是数字");
        }
    }

    private static int intField(
        Map<String, Object> request,
        String key,
        int defaultValue,
        String label,
        int min,
        int max
    ) {
        Object raw = request.get(key);
        if (raw == null || raw.toString().isBlank()) {
            return defaultValue;
        }
        int value;
        try {
            value = raw instanceof Number number
                ? number.intValue()
                : Integer.parseInt(raw.toString().trim());
        } catch (NumberFormatException exception) {
            throw new ApiException(400, label + "必须是整数");
        }
        if (value < min || value > max) {
            throw new ApiException(400, label + "需在 " + min + " 至 " + max + " 之间");
        }
        return value;
    }

    private static List<String> splitText(
        Map<String, Object> request,
        String key,
        String separator,
        int maxCount,
        int maxLength,
        String label
    ) {
        Object raw = request.get(key);
        List<String> values = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                addDistinct(values, item == null ? "" : item.toString().trim(), maxLength, label);
            }
        } else if (raw != null) {
            for (String item : raw.toString().split(separator)) {
                addDistinct(values, item.trim(), maxLength, label);
            }
        }
        if (values.size() > maxCount) {
            throw new ApiException(400, label + "最多填写 " + maxCount + " 个");
        }
        return values;
    }

    private static void addDistinct(
        List<String> values,
        String value,
        int maxLength,
        String label
    ) {
        if (value.isEmpty() || values.contains(value)) {
            return;
        }
        if (value.length() > maxLength) {
            throw new ApiException(400, label + "单项不能超过 " + maxLength + " 个字符");
        }
        values.add(value);
    }

    private <T> List<T> queryMaps(PreparedStatement statement, RowReader<T> reader)
        throws SQLException {
        List<T> rows = new ArrayList<>();
        try (ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                rows.add(reader.read(resultSet));
            }
        }
        return rows;
    }

    private <T> T firstMap(
        Connection connection,
        String sql,
        RowReader<T> reader
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                return null;
            }
            return reader.read(resultSet);
        }
    }

    private static String placeholders(int size) {
        return String.join(",", Collections.nCopies(size, "?"));
    }

    private static void bindLongs(PreparedStatement statement, List<Long> values)
        throws SQLException {
        for (int index = 0; index < values.size(); index++) {
            statement.setLong(index + 1, values.get(index));
        }
    }

    private static Map<String, Object> orderedMap(Object... values) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int index = 0; index < values.length; index += 2) {
            map.put(String.valueOf(values[index]), values[index + 1]);
        }
        return map;
    }

    private static String nextNumber(String prefix) {
        return prefix
            + LocalDateTime.now().format(NUMBER_TIME)
            + String.format("%05d", ThreadLocalRandom.current().nextInt(100_000));
    }

    private static String shipNumber(String shipmentNo) {
        return shipmentNo;
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            if (connection != null && !connection.getAutoCommit()) {
                connection.rollback();
            }
        } catch (SQLException ignored) {
            // Preserve the original failure.
        }
    }

    private boolean isRetryableTransaction(SQLException exception) {
        return exception.getErrorCode() == 1213
            || "40001".equals(exception.getSQLState());
    }

    private void sleepBeforeRetry(int attempt) throws SQLException {
        try {
            Thread.sleep(50L * attempt);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new SQLException("Transaction retry interrupted", exception);
        }
    }

    @FunctionalInterface
    private interface RowReader<T> {
        T read(ResultSet resultSet) throws SQLException;
    }

    private record CustomerAccount(
        long customerId,
        String displayName,
        BigDecimal balance,
        String status,
        int creditLevel,
        BigDecimal discountRate,
        boolean allowCredit,
        BigDecimal creditLimit
    ) {
    }

    private record Address(
        long addressId,
        String receiverName,
        String receiverPhone,
        String fullAddress
    ) {
    }

    private record BookRow(
        long bookId,
        String title,
        BigDecimal price,
        String status
    ) {
    }

    private record InventoryRow(
        long bookId,
        long locationId,
        int onHand,
        int reserved
    ) {
    }

    private record OrderHeader(
        long orderId,
        String orderNo,
        String status,
        BigDecimal payableAmount,
        BigDecimal paidAmount,
        long addressId
    ) {
    }

    private record OrderItemRow(
        long orderItemId,
        long bookId,
        int quantity,
        int reservedQuantity,
        int shippedQuantity
    ) {
    }

    private record ReservationRow(
        long reservationId,
        long locationId,
        int quantity
    ) {
    }
}
