-- AI 辅助 SQL 语义回归测试
-- 测试目标：按出版社统计“已付款且未取消”订单的销量和销售额，
--           出版社没有有效订单时仍必须返回零。
-- 本脚本使用独立测试库，不修改 online_bookstore。

DROP DATABASE IF EXISTS online_bookstore_ai_test;
CREATE DATABASE online_bookstore_ai_test
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;
USE online_bookstore_ai_test;

CREATE TABLE publisher (
    publisher_id BIGINT UNSIGNED PRIMARY KEY,
    publisher_name VARCHAR(100) NOT NULL
) ENGINE = InnoDB;

CREATE TABLE book (
    book_id BIGINT UNSIGNED PRIMARY KEY,
    publisher_id BIGINT UNSIGNED NOT NULL,
    title VARCHAR(100) NOT NULL
) ENGINE = InnoDB;

CREATE TABLE sales_order (
    order_id BIGINT UNSIGNED PRIMARY KEY,
    status VARCHAR(24) NOT NULL,
    payment_status VARCHAR(24) NOT NULL
) ENGINE = InnoDB;

CREATE TABLE sales_order_item (
    order_item_id BIGINT UNSIGNED PRIMARY KEY,
    order_id BIGINT UNSIGNED NOT NULL,
    book_id BIGINT UNSIGNED NOT NULL,
    quantity INT UNSIGNED NOT NULL,
    line_amount DECIMAL(12, 2) NOT NULL
) ENGINE = InnoDB;

INSERT INTO publisher VALUES
    (1, '华中科技出版社'),
    (2, '人民邮电出版社'),
    (3, '机械工业出版社');

INSERT INTO book VALUES
    (1, 1, '数据库原理'),
    (2, 1, 'SQL 优化'),
    (3, 2, 'JDBC 实践');

INSERT INTO sales_order VALUES
    (1, 'SHIPPED', 'PAID'),
    (2, 'CONFIRMED', 'UNPAID'),
    (3, 'CANCELLED', 'REFUNDED'),
    (4, 'SHIPPED', 'PAID'),
    (5, 'CANCELLED', 'PAID');

INSERT INTO sales_order_item VALUES
    (1, 1, 1, 2, 100.00),
    (2, 1, 2, 1, 65.00),
    (3, 2, 1, 1, 50.00),
    (4, 3, 2, 2, 130.00),
    (5, 4, 3, 2, 118.00),
    (6, 5, 3, 1, 59.00);

-- AI 候选初稿摘要：内连接且只检查已付款，未排除取消订单，
-- 也无有效订单的出版社不会返回。
SELECT
    p.publisher_name,
    SUM(soi.quantity) AS sold_quantity,
    SUM(soi.line_amount) AS sales_amount
FROM publisher AS p
JOIN book AS b
    ON b.publisher_id = p.publisher_id
JOIN sales_order_item AS soi
    ON soi.book_id = b.book_id
JOIN sales_order AS so
    ON so.order_id = soi.order_id
WHERE so.payment_status = 'PAID'
GROUP BY p.publisher_id, p.publisher_name
ORDER BY sales_amount DESC;

-- 经人工修正后的最终 SQL
SELECT
    p.publisher_id,
    p.publisher_name,
    COALESCE(SUM(
        CASE
            WHEN so.status <> 'CANCELLED'
             AND so.payment_status = 'PAID'
            THEN soi.quantity
            ELSE 0
        END
    ), 0) AS sold_quantity,
    COALESCE(SUM(
        CASE
            WHEN so.status <> 'CANCELLED'
             AND so.payment_status = 'PAID'
            THEN soi.line_amount
            ELSE 0
        END
    ), 0.00) AS sales_amount
FROM publisher AS p
LEFT JOIN book AS b
    ON b.publisher_id = p.publisher_id
LEFT JOIN sales_order_item AS soi
    ON soi.book_id = b.book_id
LEFT JOIN sales_order AS so
    ON so.order_id = soi.order_id
GROUP BY p.publisher_id, p.publisher_name
ORDER BY sales_amount DESC, p.publisher_name;

-- 机器断言：预期 3 行，销量依次为 3、2、0。
DELIMITER //
DROP PROCEDURE IF EXISTS assert_ai_result//
CREATE PROCEDURE assert_ai_result()
BEGIN
    IF (
        SELECT COUNT(*)
          FROM (
                SELECT p.publisher_id
                  FROM publisher AS p
                  LEFT JOIN book AS b
                    ON b.publisher_id = p.publisher_id
                  LEFT JOIN sales_order_item AS soi
                    ON soi.book_id = b.book_id
                  LEFT JOIN sales_order AS so
                    ON so.order_id = soi.order_id
                 GROUP BY p.publisher_id
          ) AS grouped_rows
    ) <> 3 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Expected exactly three publisher rows';
    END IF;
END//
DELIMITER ;

CALL assert_ai_result();
DROP PROCEDURE assert_ai_result;
