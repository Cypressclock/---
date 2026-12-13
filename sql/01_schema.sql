-- 网上书店管理系统：数据库结构与基础配置
-- 目标版本：MySQL 8.4 LTS（兼容仍受支持的 MySQL 8.0）
-- 文档版本：0.1（本地草稿）
-- 说明：
--   1. 本脚本只创建对象，不删除已有数据库或表。
--   2. 不包含真实口令、应用运行账户或授权语句。
--   3. 正式授权脚本和测试种子数据将在后续交付物中提供。

SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;
SET time_zone = '+08:00';

CREATE DATABASE IF NOT EXISTS online_bookstore
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_0900_ai_ci;

USE online_bookstore;

-- ============================================================
-- 1. 客户信用策略
-- ============================================================

CREATE TABLE IF NOT EXISTS credit_policy (
    credit_level       TINYINT UNSIGNED NOT NULL,
    level_name         VARCHAR(30) NOT NULL,
    discount_rate      DECIMAL(5, 4) NOT NULL,
    allow_credit       BOOLEAN NOT NULL DEFAULT FALSE,
    credit_limit       DECIMAL(12, 2) NULL,
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (credit_level),
    CONSTRAINT ck_credit_policy_level
        CHECK (credit_level BETWEEN 1 AND 5),
    CONSTRAINT ck_credit_policy_discount
        CHECK (discount_rate >= 0 AND discount_rate <= 1),
    CONSTRAINT ck_credit_policy_limit
        CHECK (credit_limit IS NULL OR credit_limit >= 0)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '五级客户信用与折扣策略';

-- ============================================================
-- 2. 图书目录域
-- ============================================================

CREATE TABLE IF NOT EXISTS publisher (
    publisher_id       BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    publisher_code     VARCHAR(32) NOT NULL,
    publisher_name     VARCHAR(150) NOT NULL,
    contact_name       VARCHAR(80) NULL,
    phone              VARCHAR(30) NULL,
    email              VARCHAR(254) NULL,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (publisher_id),
    UNIQUE KEY uk_publisher_code (publisher_code),
    UNIQUE KEY uk_publisher_name (publisher_name)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '出版社';

CREATE TABLE IF NOT EXISTS book_series (
    series_id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    series_code        VARCHAR(40) NOT NULL,
    series_name        VARCHAR(150) NOT NULL,
    description        VARCHAR(1000) NULL,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (series_id),
    UNIQUE KEY uk_book_series_code (series_code)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '丛书';

CREATE TABLE IF NOT EXISTS author (
    author_id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    author_name        VARCHAR(120) NOT NULL,
    biography          TEXT NULL,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (author_id),
    KEY idx_author_name (author_name)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '作者';

CREATE TABLE IF NOT EXISTS book (
    book_id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    isbn                VARCHAR(20) NOT NULL,
    title               VARCHAR(255) NOT NULL,
    publisher_id        BIGINT UNSIGNED NOT NULL,
    series_id           BIGINT UNSIGNED NULL,
    price               DECIMAL(10, 2) NOT NULL,
    publication_date    DATE NULL,
    table_of_contents   TEXT NULL,
    cover_url           VARCHAR(1024) NULL,
    status              VARCHAR(20) NOT NULL DEFAULT 'ON_SALE',
    created_at          DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at          DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                             ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (book_id),
    UNIQUE KEY uk_book_isbn (isbn),
    KEY idx_book_title (title),
    KEY idx_book_publisher (publisher_id),
    KEY idx_book_series (series_id),
    CONSTRAINT fk_book_publisher
        FOREIGN KEY (publisher_id) REFERENCES publisher (publisher_id),
    CONSTRAINT fk_book_series
        FOREIGN KEY (series_id) REFERENCES book_series (series_id),
    CONSTRAINT ck_book_price
        CHECK (price >= 0),
    CONSTRAINT ck_book_status
        CHECK (status IN ('ON_SALE', 'OFF_SALE', 'PREORDER'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '图书主数据';

CREATE TABLE IF NOT EXISTS book_author (
    book_id            BIGINT UNSIGNED NOT NULL,
    author_order       TINYINT UNSIGNED NOT NULL,
    author_id          BIGINT UNSIGNED NOT NULL,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (book_id, author_order),
    UNIQUE KEY uk_book_author (book_id, author_id),
    KEY idx_book_author_author (author_id),
    CONSTRAINT fk_book_author_book
        FOREIGN KEY (book_id) REFERENCES book (book_id)
        ON DELETE CASCADE,
    CONSTRAINT fk_book_author_author
        FOREIGN KEY (author_id) REFERENCES author (author_id),
    CONSTRAINT ck_book_author_order
        CHECK (author_order BETWEEN 1 AND 4)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '图书作者及作者顺序';

CREATE TABLE IF NOT EXISTS keyword (
    keyword_id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    keyword_text       VARCHAR(50) NOT NULL,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (keyword_id),
    UNIQUE KEY uk_keyword_text (keyword_text)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '图书关键词';

CREATE TABLE IF NOT EXISTS book_keyword (
    book_id            BIGINT UNSIGNED NOT NULL,
    keyword_order      TINYINT UNSIGNED NOT NULL,
    keyword_id         BIGINT UNSIGNED NOT NULL,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (book_id, keyword_order),
    UNIQUE KEY uk_book_keyword (book_id, keyword_id),
    KEY idx_book_keyword_keyword (keyword_id),
    CONSTRAINT fk_book_keyword_book
        FOREIGN KEY (book_id) REFERENCES book (book_id)
        ON DELETE CASCADE,
    CONSTRAINT fk_book_keyword_keyword
        FOREIGN KEY (keyword_id) REFERENCES keyword (keyword_id),
    CONSTRAINT ck_book_keyword_order
        CHECK (keyword_order BETWEEN 1 AND 10)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '图书关键词及顺序';

-- ============================================================
-- 3. 客户与内部员工
-- ============================================================

CREATE TABLE IF NOT EXISTS customer (
    customer_id        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    login_name         VARCHAR(64) NOT NULL,
    password_hash      VARCHAR(255) NOT NULL,
    display_name       VARCHAR(80) NOT NULL,
    email              VARCHAR(254) NULL,
    phone              VARCHAR(30) NULL,
    credit_level       TINYINT UNSIGNED NOT NULL DEFAULT 1,
    balance            DECIMAL(12, 2) NOT NULL DEFAULT 0,
    status             VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (customer_id),
    UNIQUE KEY uk_customer_login_name (login_name),
    UNIQUE KEY uk_customer_email (email),
    KEY idx_customer_status_credit (status, credit_level),
    CONSTRAINT fk_customer_credit_policy
        FOREIGN KEY (credit_level) REFERENCES credit_policy (credit_level),
    CONSTRAINT ck_customer_status
        CHECK (status IN ('ACTIVE', 'BLOCKED', 'CLOSED'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '顾客账户';

CREATE TABLE IF NOT EXISTS customer_address (
    address_id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    customer_id        BIGINT UNSIGNED NOT NULL,
    receiver_name      VARCHAR(80) NOT NULL,
    receiver_phone     VARCHAR(30) NOT NULL,
    province           VARCHAR(60) NOT NULL,
    city               VARCHAR(60) NOT NULL,
    district           VARCHAR(60) NULL,
    address_line       VARCHAR(300) NOT NULL,
    is_default         BOOLEAN NOT NULL DEFAULT FALSE,
    is_active          BOOLEAN NOT NULL DEFAULT TRUE,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (address_id),
    KEY idx_customer_address_customer (customer_id, is_active, is_default),
    CONSTRAINT fk_customer_address_customer
        FOREIGN KEY (customer_id) REFERENCES customer (customer_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '顾客收货地址';

CREATE TABLE IF NOT EXISTS staff_user (
    staff_id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    username           VARCHAR(64) NOT NULL,
    password_hash      VARCHAR(255) NOT NULL,
    full_name          VARCHAR(80) NOT NULL,
    role_code          VARCHAR(20) NOT NULL,
    is_active          BOOLEAN NOT NULL DEFAULT TRUE,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (staff_id),
    UNIQUE KEY uk_staff_username (username),
    CONSTRAINT ck_staff_role
        CHECK (role_code IN ('ADMIN', 'CATALOG', 'PURCHASE', 'SALES', 'WAREHOUSE'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '书店内部员工账户';

-- ============================================================
-- 4. 供应商、库存与缺书
-- ============================================================

CREATE TABLE IF NOT EXISTS supplier (
    supplier_id        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    supplier_code      VARCHAR(32) NOT NULL,
    supplier_name      VARCHAR(150) NOT NULL,
    contact_name       VARCHAR(80) NULL,
    phone              VARCHAR(30) NULL,
    email              VARCHAR(254) NULL,
    address_line       VARCHAR(300) NULL,
    status             VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (supplier_id),
    UNIQUE KEY uk_supplier_code (supplier_code),
    UNIQUE KEY uk_supplier_name (supplier_name),
    CONSTRAINT ck_supplier_status
        CHECK (status IN ('ACTIVE', 'INACTIVE'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '供应商';

CREATE TABLE IF NOT EXISTS book_supplier (
    book_id            BIGINT UNSIGNED NOT NULL,
    supplier_id        BIGINT UNSIGNED NOT NULL,
    supplier_book_code VARCHAR(64) NULL,
    purchase_price     DECIMAL(10, 2) NULL,
    lead_time_days     SMALLINT UNSIGNED NULL,
    is_active          BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (book_id, supplier_id),
    KEY idx_book_supplier_supplier (supplier_id, is_active),
    CONSTRAINT fk_book_supplier_book
        FOREIGN KEY (book_id) REFERENCES book (book_id),
    CONSTRAINT fk_book_supplier_supplier
        FOREIGN KEY (supplier_id) REFERENCES supplier (supplier_id),
    CONSTRAINT ck_book_supplier_price
        CHECK (purchase_price IS NULL OR purchase_price >= 0)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '图书与供应商供货关系';

CREATE TABLE IF NOT EXISTS inventory_location (
    location_id        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    location_code      VARCHAR(32) NOT NULL,
    location_name      VARCHAR(100) NOT NULL,
    description        VARCHAR(500) NULL,
    is_active          BOOLEAN NOT NULL DEFAULT TRUE,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (location_id),
    UNIQUE KEY uk_inventory_location_code (location_code)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '仓库、库区或书架';

CREATE TABLE IF NOT EXISTS inventory (
    book_id            BIGINT UNSIGNED NOT NULL,
    location_id        BIGINT UNSIGNED NOT NULL,
    quantity_on_hand   INT UNSIGNED NOT NULL DEFAULT 0,
    quantity_reserved  INT UNSIGNED NOT NULL DEFAULT 0,
    min_stock          INT UNSIGNED NOT NULL DEFAULT 0,
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (book_id, location_id),
    KEY idx_inventory_location (location_id),
    CONSTRAINT fk_inventory_book
        FOREIGN KEY (book_id) REFERENCES book (book_id),
    CONSTRAINT fk_inventory_location
        FOREIGN KEY (location_id) REFERENCES inventory_location (location_id),
    CONSTRAINT ck_inventory_reserved
        CHECK (quantity_reserved <= quantity_on_hand)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '图书在各库存地点的在库与预留数量';

CREATE TABLE IF NOT EXISTS shortage_request (
    shortage_id        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    book_id            BIGINT UNSIGNED NULL,
    requested_isbn     VARCHAR(20) NULL,
    requested_title    VARCHAR(255) NULL,
    requested_publisher VARCHAR(150) NULL,
    customer_id        BIGINT UNSIGNED NULL,
    supplier_id        BIGINT UNSIGNED NULL,
    source             VARCHAR(20) NOT NULL,
    requested_quantity INT UNSIGNED NOT NULL,
    status             VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    note               VARCHAR(500) NULL,
    registered_at      DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (shortage_id),
    KEY idx_shortage_book_status (book_id, status, registered_at),
    KEY idx_shortage_customer (customer_id, status),
    KEY idx_shortage_supplier (supplier_id, status),
    CONSTRAINT fk_shortage_book
        FOREIGN KEY (book_id) REFERENCES book (book_id),
    CONSTRAINT fk_shortage_customer
        FOREIGN KEY (customer_id) REFERENCES customer (customer_id),
    CONSTRAINT fk_shortage_supplier
        FOREIGN KEY (supplier_id) REFERENCES supplier (supplier_id),
    CONSTRAINT ck_shortage_source
        CHECK (source IN ('MANUAL', 'LOW_STOCK', 'CUSTOMER', 'BACKORDER')),
    CONSTRAINT ck_shortage_quantity
        CHECK (requested_quantity > 0),
    CONSTRAINT ck_shortage_status
        CHECK (status IN ('OPEN', 'ORDERED', 'FULFILLED', 'CANCELLED'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '缺书登记及顾客缺书请求';

-- ============================================================
-- 5. 采购域
-- ============================================================

CREATE TABLE IF NOT EXISTS purchase_order (
    purchase_id        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    purchase_no        VARCHAR(32) NOT NULL,
    supplier_id        BIGINT UNSIGNED NOT NULL,
    status             VARCHAR(24) NOT NULL DEFAULT 'DRAFT',
    ordered_at         DATETIME(6) NULL,
    expected_at        DATETIME(6) NULL,
    completed_at       DATETIME(6) NULL,
    note               VARCHAR(500) NULL,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (purchase_id),
    UNIQUE KEY uk_purchase_no (purchase_no),
    KEY idx_purchase_supplier_status (supplier_id, status, ordered_at),
    CONSTRAINT fk_purchase_supplier
        FOREIGN KEY (supplier_id) REFERENCES supplier (supplier_id),
    CONSTRAINT ck_purchase_status
        CHECK (status IN (
            'DRAFT',
            'ORDERED',
            'PARTIALLY_RECEIVED',
            'RECEIVED',
            'CANCELLED'
        ))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '采购单';

CREATE TABLE IF NOT EXISTS purchase_order_item (
    purchase_item_id   BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    purchase_id        BIGINT UNSIGNED NOT NULL,
    book_id            BIGINT UNSIGNED NOT NULL,
    quantity           INT UNSIGNED NOT NULL,
    unit_cost          DECIMAL(10, 2) NOT NULL,
    received_quantity  INT UNSIGNED NOT NULL DEFAULT 0,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (purchase_item_id),
    UNIQUE KEY uk_purchase_item_book (purchase_id, book_id),
    KEY idx_purchase_item_book (book_id),
    CONSTRAINT fk_purchase_item_order
        FOREIGN KEY (purchase_id) REFERENCES purchase_order (purchase_id)
        ON DELETE CASCADE,
    CONSTRAINT fk_purchase_item_book
        FOREIGN KEY (book_id) REFERENCES book (book_id),
    CONSTRAINT ck_purchase_item_quantity
        CHECK (quantity > 0),
    CONSTRAINT ck_purchase_item_cost
        CHECK (unit_cost >= 0),
    CONSTRAINT ck_purchase_item_received
        CHECK (received_quantity <= quantity)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '采购单明细';

-- ============================================================
-- 6. 销售订单域
-- ============================================================

CREATE TABLE IF NOT EXISTS sales_order (
    order_id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    order_no            VARCHAR(32) NOT NULL,
    customer_id         BIGINT UNSIGNED NOT NULL,
    shipping_address_id BIGINT UNSIGNED NOT NULL,
    status              VARCHAR(24) NOT NULL DEFAULT 'CREATED',
    payment_status      VARCHAR(24) NOT NULL DEFAULT 'UNPAID',
    discount_rate       DECIMAL(5, 4) NOT NULL,
    subtotal_amount     DECIMAL(12, 2) NOT NULL,
    discount_amount     DECIMAL(12, 2) NOT NULL DEFAULT 0,
    payable_amount      DECIMAL(12, 2) NOT NULL,
    paid_amount         DECIMAL(12, 2) NOT NULL DEFAULT 0,
    ordered_at          DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_at          DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at          DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                             ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (order_id),
    UNIQUE KEY uk_sales_order_no (order_no),
    KEY idx_sales_order_customer_time (customer_id, ordered_at),
    KEY idx_sales_order_status (status, payment_status),
    KEY idx_sales_order_address (shipping_address_id),
    CONSTRAINT fk_sales_order_customer
        FOREIGN KEY (customer_id) REFERENCES customer (customer_id),
    CONSTRAINT fk_sales_order_address
        FOREIGN KEY (shipping_address_id) REFERENCES customer_address (address_id),
    CONSTRAINT ck_sales_order_status
        CHECK (status IN (
            'CREATED',
            'CONFIRMED',
            'PARTIALLY_SHIPPED',
            'SHIPPED',
            'COMPLETED',
            'CANCELLED'
        )),
    CONSTRAINT ck_sales_order_payment_status
        CHECK (payment_status IN ('UNPAID', 'PARTIALLY_PAID', 'PAID', 'REFUNDED')),
    CONSTRAINT ck_sales_order_discount
        CHECK (discount_rate >= 0 AND discount_rate <= 1),
    CONSTRAINT ck_sales_order_amounts
        CHECK (
            subtotal_amount >= 0
            AND discount_amount >= 0
            AND payable_amount >= 0
            AND paid_amount >= 0
            AND payable_amount = subtotal_amount - discount_amount
        )
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '顾客销售订单';

CREATE TABLE IF NOT EXISTS sales_order_item (
    order_item_id      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    order_id           BIGINT UNSIGNED NOT NULL,
    book_id            BIGINT UNSIGNED NOT NULL,
    quantity           INT UNSIGNED NOT NULL,
    unit_price         DECIMAL(10, 2) NOT NULL,
    discount_rate      DECIMAL(5, 4) NOT NULL,
    line_amount        DECIMAL(12, 2) NOT NULL,
    reserved_quantity  INT UNSIGNED NOT NULL DEFAULT 0,
    shipped_quantity   INT UNSIGNED NOT NULL DEFAULT 0,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (order_item_id),
    UNIQUE KEY uk_sales_order_item_book (order_id, book_id),
    KEY idx_sales_order_item_book (book_id),
    CONSTRAINT fk_sales_order_item_order
        FOREIGN KEY (order_id) REFERENCES sales_order (order_id)
        ON DELETE CASCADE,
    CONSTRAINT fk_sales_order_item_book
        FOREIGN KEY (book_id) REFERENCES book (book_id),
    CONSTRAINT ck_sales_order_item_quantity
        CHECK (quantity > 0),
    CONSTRAINT ck_sales_order_item_price
        CHECK (unit_price >= 0 AND line_amount >= 0),
    CONSTRAINT ck_sales_order_item_discount
        CHECK (discount_rate >= 0 AND discount_rate <= 1),
    CONSTRAINT ck_sales_order_item_progress
        CHECK (reserved_quantity + shipped_quantity <= quantity)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '销售订单明细';

CREATE TABLE IF NOT EXISTS inventory_reservation (
    reservation_id     BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    order_item_id      BIGINT UNSIGNED NOT NULL,
    book_id            BIGINT UNSIGNED NOT NULL,
    location_id        BIGINT UNSIGNED NOT NULL,
    quantity           INT UNSIGNED NOT NULL,
    status             VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (reservation_id),
    UNIQUE KEY uk_reservation_item_location (order_item_id, book_id, location_id),
    KEY idx_reservation_status_inventory (status, book_id, location_id),
    CONSTRAINT fk_reservation_order_item
        FOREIGN KEY (order_item_id) REFERENCES sales_order_item (order_item_id)
        ON DELETE CASCADE,
    CONSTRAINT fk_reservation_inventory
        FOREIGN KEY (book_id, location_id)
        REFERENCES inventory (book_id, location_id),
    CONSTRAINT ck_reservation_quantity
        CHECK (
            (status = 'ACTIVE' AND quantity > 0)
            OR (status IN ('CONSUMED', 'RELEASED') AND quantity >= 0)
        ),
    CONSTRAINT ck_reservation_status
        CHECK (status IN ('ACTIVE', 'CONSUMED', 'RELEASED'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '订单对具体库存地点的有效预留';

CREATE TABLE IF NOT EXISTS payment (
    payment_id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    order_id            BIGINT UNSIGNED NOT NULL,
    idempotency_key     VARCHAR(64) NOT NULL,
    amount              DECIMAL(12, 2) NOT NULL,
    method              VARCHAR(20) NOT NULL,
    status              VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    external_reference  VARCHAR(128) NULL,
    paid_at             DATETIME(6) NULL,
    created_at          DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at          DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                             ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (payment_id),
    UNIQUE KEY uk_payment_idempotency (idempotency_key),
    KEY idx_payment_order_status (order_id, status, paid_at),
    CONSTRAINT fk_payment_order
        FOREIGN KEY (order_id) REFERENCES sales_order (order_id),
    CONSTRAINT ck_payment_amount
        CHECK (amount > 0),
    CONSTRAINT ck_payment_method
        CHECK (method IN ('CASH', 'CARD', 'ONLINE', 'TRANSFER', 'ACCOUNT')),
    CONSTRAINT ck_payment_status
        CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'REFUNDED'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '订单付款记录';

CREATE TABLE IF NOT EXISTS account_transaction (
    account_txn_id     BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    customer_id        BIGINT UNSIGNED NOT NULL,
    order_id           BIGINT UNSIGNED NULL,
    txn_type           VARCHAR(20) NOT NULL,
    amount             DECIMAL(12, 2) NOT NULL,
    balance_after      DECIMAL(12, 2) NOT NULL,
    reference_no       VARCHAR(64) NOT NULL,
    description        VARCHAR(500) NULL,
    occurred_at        DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (account_txn_id),
    UNIQUE KEY uk_account_txn_reference (reference_no),
    KEY idx_account_txn_customer_time (customer_id, occurred_at),
    KEY idx_account_txn_order (order_id),
    CONSTRAINT fk_account_txn_customer
        FOREIGN KEY (customer_id) REFERENCES customer (customer_id),
    CONSTRAINT fk_account_txn_order
        FOREIGN KEY (order_id) REFERENCES sales_order (order_id),
    CONSTRAINT ck_account_txn_type
        CHECK (txn_type IN ('RECHARGE', 'PAYMENT', 'REFUND', 'ADJUSTMENT')),
    CONSTRAINT ck_account_txn_amount
        CHECK (amount <> 0)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '顾客账户余额流水';

-- ============================================================
-- 7. 发货与库存流水
-- ============================================================

CREATE TABLE IF NOT EXISTS shipment (
    shipment_id        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    order_id           BIGINT UNSIGNED NOT NULL,
    shipment_no        VARCHAR(32) NOT NULL,
    receiver_name      VARCHAR(80) NOT NULL,
    receiver_phone     VARCHAR(30) NOT NULL,
    full_address       VARCHAR(500) NOT NULL,
    carrier            VARCHAR(100) NULL,
    tracking_number    VARCHAR(100) NULL,
    status             VARCHAR(20) NOT NULL DEFAULT 'PREPARED',
    shipped_at         DATETIME(6) NULL,
    delivered_at       DATETIME(6) NULL,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
                            ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (shipment_id),
    UNIQUE KEY uk_shipment_no (shipment_no),
    KEY idx_shipment_order_status (order_id, status, shipped_at),
    CONSTRAINT fk_shipment_order
        FOREIGN KEY (order_id) REFERENCES sales_order (order_id),
    CONSTRAINT ck_shipment_status
        CHECK (status IN ('PREPARED', 'SHIPPED', 'DELIVERED', 'CANCELLED'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '发货批次与地址快照';

CREATE TABLE IF NOT EXISTS shipment_item (
    shipment_item_id   BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    shipment_id        BIGINT UNSIGNED NOT NULL,
    order_item_id      BIGINT UNSIGNED NOT NULL,
    quantity           INT UNSIGNED NOT NULL,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (shipment_item_id),
    UNIQUE KEY uk_shipment_item_order_item (shipment_id, order_item_id),
    KEY idx_shipment_item_order_item (order_item_id),
    CONSTRAINT fk_shipment_item_shipment
        FOREIGN KEY (shipment_id) REFERENCES shipment (shipment_id)
        ON DELETE CASCADE,
    CONSTRAINT fk_shipment_item_order_item
        FOREIGN KEY (order_item_id) REFERENCES sales_order_item (order_item_id),
    CONSTRAINT ck_shipment_item_quantity
        CHECK (quantity > 0)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '发货批次中的图书明细';

CREATE TABLE IF NOT EXISTS inventory_movement (
    movement_id        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    book_id            BIGINT UNSIGNED NOT NULL,
    location_id        BIGINT UNSIGNED NOT NULL,
    movement_type      VARCHAR(20) NOT NULL,
    quantity_change    INT NOT NULL,
    reference_type     VARCHAR(30) NULL,
    reference_id       BIGINT UNSIGNED NULL,
    operator_staff_id  BIGINT UNSIGNED NULL,
    note               VARCHAR(500) NULL,
    occurred_at        DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (movement_id),
    KEY idx_inventory_movement_book_time (book_id, occurred_at),
    KEY idx_inventory_movement_location (location_id, occurred_at),
    KEY idx_inventory_movement_reference (reference_type, reference_id),
    CONSTRAINT fk_inventory_movement_inventory
        FOREIGN KEY (book_id, location_id)
        REFERENCES inventory (book_id, location_id),
    CONSTRAINT fk_inventory_movement_operator
        FOREIGN KEY (operator_staff_id) REFERENCES staff_user (staff_id),
    CONSTRAINT ck_inventory_movement_type
        CHECK (movement_type IN (
            'PURCHASE_IN',
            'SALE_OUT',
            'RETURN_IN',
            'ADJUSTMENT'
        )),
    CONSTRAINT ck_inventory_movement_quantity
        CHECK (quantity_change <> 0)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '库存变化审计流水';

-- ============================================================
-- 8. 数量限制触发器
-- ============================================================

DELIMITER //

CREATE TRIGGER IF NOT EXISTS trg_book_author_max_four
BEFORE INSERT ON book_author
FOR EACH ROW
BEGIN
    IF (SELECT COUNT(*) FROM book_author WHERE book_id = NEW.book_id) >= 4 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'A book can have at most four authors';
    END IF;
END//

CREATE TRIGGER IF NOT EXISTS trg_book_keyword_max_ten
BEFORE INSERT ON book_keyword
FOR EACH ROW
BEGIN
    IF (SELECT COUNT(*) FROM book_keyword WHERE book_id = NEW.book_id) >= 10 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'A book can have at most ten keywords';
    END IF;
END//

DELIMITER ;

-- ============================================================
-- 9. 信用策略基础数据
-- ============================================================

INSERT INTO credit_policy (
    credit_level,
    level_name,
    discount_rate,
    allow_credit,
    credit_limit
)
VALUES
    (1, '一级', 0.9000, FALSE, 0.00),
    (2, '二级', 0.8500, FALSE, 0.00),
    (3, '三级', 0.8500, TRUE, 500.00),
    (4, '四级', 0.8000, TRUE, 2000.00),
    (5, '五级', 0.7500, TRUE, NULL)
ON DUPLICATE KEY UPDATE
    level_name = VALUES(level_name),
    discount_rate = VALUES(discount_rate),
    allow_credit = VALUES(allow_credit),
    credit_limit = VALUES(credit_limit);

-- ============================================================
-- 10. 查询视图
-- ============================================================

CREATE OR REPLACE VIEW v_book_catalog AS
SELECT
    b.book_id,
    b.isbn,
    b.title,
    b.price,
    b.status,
    b.publication_date,
    b.cover_url,
    p.publisher_id,
    p.publisher_name,
    s.series_id,
    s.series_name,
    COALESCE(a.author_list, '') AS author_list,
    COALESCE(k.keyword_list, '') AS keyword_list,
    COALESCE(i.on_hand, 0) AS total_on_hand,
    COALESCE(i.reserved, 0) AS total_reserved,
    COALESCE(i.on_hand, 0) - COALESCE(i.reserved, 0) AS available_quantity
FROM book AS b
JOIN publisher AS p
    ON p.publisher_id = b.publisher_id
LEFT JOIN book_series AS s
    ON s.series_id = b.series_id
LEFT JOIN (
    SELECT
        ba.book_id,
        GROUP_CONCAT(
            CONCAT(a.author_name, '(', ba.author_order, ')')
            ORDER BY ba.author_order
            SEPARATOR ' | '
        ) AS author_list
    FROM book_author AS ba
    JOIN author AS a
        ON a.author_id = ba.author_id
    GROUP BY ba.book_id
) AS a
    ON a.book_id = b.book_id
LEFT JOIN (
    SELECT
        bk.book_id,
        GROUP_CONCAT(
            k.keyword_text
            ORDER BY bk.keyword_order
            SEPARATOR ','
        ) AS keyword_list
    FROM book_keyword AS bk
    JOIN keyword AS k
        ON k.keyword_id = bk.keyword_id
    GROUP BY bk.book_id
) AS k
    ON k.book_id = b.book_id
LEFT JOIN (
    SELECT
        book_id,
        SUM(quantity_on_hand) AS on_hand,
        SUM(quantity_reserved) AS reserved
    FROM inventory
    GROUP BY book_id
) AS i
    ON i.book_id = b.book_id;

CREATE OR REPLACE VIEW v_inventory_availability AS
SELECT
    b.book_id,
    b.isbn,
    b.title,
    COALESCE(SUM(i.quantity_on_hand), 0) AS total_on_hand,
    COALESCE(SUM(i.quantity_reserved), 0) AS total_reserved,
    COALESCE(SUM(i.quantity_on_hand), 0)
        - COALESCE(SUM(i.quantity_reserved), 0) AS available_quantity,
    COALESCE(SUM(i.min_stock), 0) AS total_min_stock,
    CASE
        WHEN COALESCE(SUM(i.quantity_on_hand), 0)
             < COALESCE(SUM(i.min_stock), 0)
        THEN TRUE
        ELSE FALSE
    END AS below_min_stock
FROM book AS b
LEFT JOIN inventory AS i
    ON i.book_id = b.book_id
GROUP BY b.book_id, b.isbn, b.title;

CREATE OR REPLACE VIEW v_customer_order_summary AS
SELECT
    so.order_id,
    so.order_no,
    so.customer_id,
    c.display_name,
    so.status,
    so.payment_status,
    so.discount_rate,
    so.subtotal_amount,
    so.discount_amount,
    so.payable_amount,
    so.paid_amount,
    so.ordered_at,
    COALESCE(oi.total_units, 0) AS total_units,
    COALESCE(sp.shipment_count, 0) AS shipment_count,
    COALESCE(sp.delivered_count, 0) AS delivered_count
FROM sales_order AS so
JOIN customer AS c
    ON c.customer_id = so.customer_id
LEFT JOIN (
    SELECT
        order_id,
        SUM(quantity) AS total_units
    FROM sales_order_item
    GROUP BY order_id
) AS oi
    ON oi.order_id = so.order_id
LEFT JOIN (
    SELECT
        order_id,
        COUNT(*) AS shipment_count,
        SUM(CASE WHEN status = 'DELIVERED' THEN 1 ELSE 0 END) AS delivered_count
    FROM shipment
    GROUP BY order_id
) AS sp
    ON sp.order_id = so.order_id;
