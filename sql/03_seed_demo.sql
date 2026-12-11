-- 网上书店管理系统：本地演示数据
-- 特点：
--   1. 只使用 1000 以上的演示 ID，可重复执行。
--   2. 不创建已知明文口令，不用于正式身份认证。
--   3. 不删除已有业务数据。

USE online_bookstore;

INSERT INTO publisher (
    publisher_id, publisher_code, publisher_name, contact_name, phone, email
)
VALUES
    (1001, 'PUB-DEMO-01', '华中科技出版社', '陈老师', '027-10000001', 'publisher1@example.test'),
    (1002, 'PUB-DEMO-02', '人民邮电出版社', '王老师', '010-10000002', 'publisher2@example.test'),
    (1003, 'PUB-DEMO-03', '机械工业出版社', '李老师', '010-10000003', 'publisher3@example.test'),
    (1004, 'PUB-DEMO-04', '电子工业出版社', '赵老师', '010-10000004', 'publisher4@example.test')
ON DUPLICATE KEY UPDATE
    publisher_name = VALUES(publisher_name),
    contact_name = VALUES(contact_name);

INSERT INTO book_series (
    series_id, series_code, series_name, description
)
VALUES
    (1001, 'SER-DEMO-01', '数据库课程丛书', '数据库理论与工程实践'),
    (1002, 'SER-DEMO-02', '软件工程实践丛书', '面向真实项目的软件工程')
ON DUPLICATE KEY UPDATE
    series_name = VALUES(series_name),
    description = VALUES(description);

INSERT INTO author (
    author_id, author_name, biography
)
VALUES
    (1001, '吕泽华', '数据库系统课程教师'),
    (1002, '林晓舟', '数据库工程师'),
    (1003, '周启明', '软件架构师'),
    (1004, '陈思远', '后端开发工程师'),
    (1005, '许安然', '前端设计师'),
    (1006, '宋知行', '数据平台工程师')
ON DUPLICATE KEY UPDATE
    author_name = VALUES(author_name),
    biography = VALUES(biography);

INSERT INTO book (
    book_id, isbn, title, publisher_id, series_id, price,
    publication_date, table_of_contents, cover_url, status
)
VALUES
    (1001, '9787111001001', 'MySQL 8 数据库系统原理', 1001, 1001, 79.00,
     '2025-03-01', '数据库基础、SQL、事务、索引与性能优化', NULL, 'ON_SALE'),
    (1002, '9787111001002', '数据库事务与并发控制', 1001, 1001, 68.00,
     '2025-06-01', 'ACID、隔离级别、锁、死锁与恢复', NULL, 'ON_SALE'),
    (1003, '9787111001003', 'Java 17 核心编程', 1002, NULL, 99.00,
     '2024-09-01', '语言基础、集合、并发与模块化', NULL, 'ON_SALE'),
    (1004, '9787111001004', 'JDBC 数据库应用开发', 1002, 1002, 59.00,
     '2025-01-01', '连接、参数化 SQL、事务边界与资源释放', NULL, 'ON_SALE'),
    (1005, '9787111001005', '软件工程：从需求到交付', 1003, 1002, 89.00,
     '2024-11-01', '需求分析、架构、测试与交付', NULL, 'ON_SALE'),
    (1006, '9787111001006', 'Web 前端交互设计', 1004, NULL, 72.00,
     '2025-02-01', '布局、交互、可访问性与响应式设计', NULL, 'ON_SALE'),
    (1007, '9787111001007', 'SQL 查询优化实战', 1001, 1001, 86.00,
     '2025-07-01', '执行计划、索引选择与查询改写', NULL, 'ON_SALE'),
    (1008, '9787111001008', '数据库备份与恢复', 1002, 1001, 64.00,
     '2025-08-01', '逻辑备份、时间点恢复与一致性校验', NULL, 'ON_SALE'),
    (1009, '9787111001009', '信息系统安全基础', 1003, NULL, 76.00,
     '2024-08-01', '身份认证、最小权限与安全编码', NULL, 'ON_SALE'),
    (1010, '9787111001010', '数据结构与算法导引', 1003, NULL, 82.00,
     '2024-07-01', '线性结构、树、图与算法分析', NULL, 'ON_SALE'),
    (1011, '9787111001011', '分布式系统概念', 1004, NULL, 108.00,
     '2025-04-01', '一致性、复制、分区与容错', NULL, 'PREORDER'),
    (1012, '9787111001012', '工程测试与质量保证', 1002, 1002, 69.00,
     '2025-05-01', '单元测试、集成测试与质量度量', NULL, 'ON_SALE')
ON DUPLICATE KEY UPDATE
    title = VALUES(title),
    publisher_id = VALUES(publisher_id),
    series_id = VALUES(series_id),
    price = VALUES(price),
    table_of_contents = VALUES(table_of_contents),
    status = VALUES(status);

INSERT INTO book_author (
    book_id, author_order, author_id
)
VALUES
    (1001, 1, 1001), (1001, 2, 1002),
    (1002, 1, 1002),
    (1003, 1, 1004),
    (1004, 1, 1004),
    (1005, 1, 1003), (1005, 2, 1006),
    (1006, 1, 1005),
    (1007, 1, 1006), (1007, 2, 1002),
    (1008, 1, 1002),
    (1009, 1, 1003),
    (1010, 1, 1004),
    (1011, 1, 1003),
    (1012, 1, 1006)
ON DUPLICATE KEY UPDATE
    author_id = VALUES(author_id);

INSERT INTO keyword (
    keyword_id, keyword_text
)
VALUES
    (1001, '数据库'),
    (1002, 'MySQL'),
    (1003, 'Java'),
    (1004, 'JDBC'),
    (1005, '软件工程'),
    (1006, 'SQL'),
    (1007, 'Web'),
    (1008, '安全'),
    (1009, '测试'),
    (1010, '分布式'),
    (1011, '课程设计')
ON DUPLICATE KEY UPDATE
    keyword_text = VALUES(keyword_text);

INSERT INTO book_keyword (
    book_id, keyword_order, keyword_id
)
VALUES
    (1001, 1, 1001), (1001, 2, 1002),
    (1002, 1, 1001),
    (1003, 1, 1003),
    (1004, 1, 1003), (1004, 2, 1004),
    (1005, 1, 1005),
    (1006, 1, 1007),
    (1007, 1, 1002), (1007, 2, 1006),
    (1008, 1, 1001),
    (1009, 1, 1008),
    (1010, 1, 1003),
    (1011, 1, 1010),
    (1012, 1, 1009)
ON DUPLICATE KEY UPDATE
    keyword_id = VALUES(keyword_id);

INSERT INTO supplier (
    supplier_id, supplier_code, supplier_name, contact_name, phone, email, address_line, status
)
VALUES
    (1001, 'SUP-DEMO-01', '华中图书发行中心', '刘经理', '027-20000001', 'supplier1@example.test', '武汉市洪山区', 'ACTIVE'),
    (1002, 'SUP-DEMO-02', '京北教材供应链', '孙经理', '010-20000002', 'supplier2@example.test', '北京市海淀区', 'ACTIVE')
ON DUPLICATE KEY UPDATE
    supplier_name = VALUES(supplier_name),
    contact_name = VALUES(contact_name),
    status = VALUES(status);

INSERT INTO book_supplier (
    book_id, supplier_id, supplier_book_code, purchase_price, lead_time_days, is_active
)
SELECT b.book_id, 1001, CONCAT('HZ-', b.book_id), ROUND(b.price * 0.68, 2), 3, TRUE
  FROM book AS b
 WHERE b.book_id BETWEEN 1001 AND 1012
ON DUPLICATE KEY UPDATE
    supplier_book_code = VALUES(supplier_book_code),
    purchase_price = VALUES(purchase_price),
    lead_time_days = VALUES(lead_time_days),
    is_active = VALUES(is_active);

INSERT INTO inventory_location (
    location_id, location_code, location_name, description, is_active
)
VALUES
    (1001, 'MAIN-A', '主库 A 区', '课程演示默认库区', TRUE),
    (1002, 'OVERFLOW-B', '补货 B 区', '低库存补货库区', TRUE)
ON DUPLICATE KEY UPDATE
    location_name = VALUES(location_name),
    description = VALUES(description),
    is_active = VALUES(is_active);

INSERT INTO inventory (
    book_id, location_id, quantity_on_hand, quantity_reserved, min_stock
)
VALUES
    (1001, 1001, 18, 0, 5),
    (1002, 1001, 7, 0, 4),
    (1003, 1001, 15, 0, 5),
    (1004, 1001, 3, 0, 4),
    (1005, 1001, 9, 0, 3),
    (1006, 1001, 12, 0, 4),
    (1007, 1001, 2, 0, 3),
    (1008, 1001, 8, 0, 3),
    (1009, 1001, 6, 0, 3),
    (1010, 1001, 10, 0, 4),
    (1011, 1001, 0, 0, 2),
    (1012, 1001, 11, 0, 4)
ON DUPLICATE KEY UPDATE
    quantity_on_hand = GREATEST(inventory.quantity_on_hand, VALUES(quantity_on_hand)),
    min_stock = VALUES(min_stock);

INSERT INTO customer (
    customer_id, login_name, password_hash, display_name, email, phone,
    credit_level, balance, status
)
VALUES
    (1001, 'demo_customer_1', 'PROTOTYPE_ACCOUNT_NOT_FOR_LOGIN', '林小满', 'customer1@example.test', '13800001001', 1, 300.00, 'ACTIVE'),
    (1002, 'demo_customer_2', 'PROTOTYPE_ACCOUNT_NOT_FOR_LOGIN', '陈星河', 'customer2@example.test', '13800001002', 3, 120.00, 'ACTIVE'),
    (1003, 'demo_customer_3', 'PROTOTYPE_ACCOUNT_NOT_FOR_LOGIN', '周明远', 'customer3@example.test', '13800001003', 5, 500.00, 'ACTIVE')
ON DUPLICATE KEY UPDATE
    display_name = VALUES(display_name),
    email = VALUES(email),
    phone = VALUES(phone),
    credit_level = VALUES(credit_level),
    status = VALUES(status);

INSERT INTO customer_address (
    address_id, customer_id, receiver_name, receiver_phone,
    province, city, district, address_line, is_default
)
VALUES
    (1001, 1001, '林小满', '13800001001', '湖北省', '武汉市', '洪山区', '珞喻路 1037 号 1 栋 201', TRUE),
    (1002, 1002, '陈星河', '13800001002', '湖北省', '武汉市', '武昌区', '中北路 88 号 3 单元 602', TRUE),
    (1003, 1003, '周明远', '13800001003', '湖南省', '长沙市', '岳麓区', '麓山南路 26 号 5 栋 301', TRUE)
ON DUPLICATE KEY UPDATE
    receiver_name = VALUES(receiver_name),
    receiver_phone = VALUES(receiver_phone),
    province = VALUES(province),
    city = VALUES(city),
    district = VALUES(district),
    address_line = VALUES(address_line),
    is_default = VALUES(is_default);

INSERT INTO staff_user (
    staff_id, username, password_hash, full_name, role_code, is_active
)
VALUES
    (1001, 'demo_admin', 'PROTOTYPE_ACCOUNT_NOT_FOR_LOGIN', '演示管理员', 'ADMIN', TRUE),
    (1002, 'demo_warehouse', 'PROTOTYPE_ACCOUNT_NOT_FOR_LOGIN', '演示仓管员', 'WAREHOUSE', TRUE)
ON DUPLICATE KEY UPDATE
    full_name = VALUES(full_name),
    role_code = VALUES(role_code),
    is_active = VALUES(is_active);
