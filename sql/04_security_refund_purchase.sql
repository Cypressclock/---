-- 网上书店管理系统：认证、会话、退款与采购扩展
-- 可在已有数据库上重复执行。

USE online_bookstore;

-- 订单取消信息
SET @has_cancelled_at := (
    SELECT COUNT(*)
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'sales_order'
       AND column_name = 'cancelled_at'
);
SET @sql := IF(
    @has_cancelled_at = 0,
    'ALTER TABLE sales_order ADD COLUMN cancelled_at DATETIME(6) NULL AFTER paid_amount',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_cancel_reason := (
    SELECT COUNT(*)
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'sales_order'
       AND column_name = 'cancel_reason'
);
SET @sql := IF(
    @has_cancel_reason = 0,
    'ALTER TABLE sales_order ADD COLUMN cancel_reason VARCHAR(500) NULL AFTER cancelled_at',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 目录外缺书登记：允许不关联已有图书，并记录询价书目信息
SET @book_nullable := (
    SELECT is_nullable
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'shortage_request'
       AND column_name = 'book_id'
);
SET @sql := IF(
    @book_nullable = 'NO',
    'ALTER TABLE shortage_request MODIFY COLUMN book_id BIGINT UNSIGNED NULL',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_requested_isbn := (
    SELECT COUNT(*)
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'shortage_request'
       AND column_name = 'requested_isbn'
);
SET @sql := IF(
    @has_requested_isbn = 0,
    'ALTER TABLE shortage_request ADD COLUMN requested_isbn VARCHAR(20) NULL AFTER book_id',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_requested_title := (
    SELECT COUNT(*)
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'shortage_request'
       AND column_name = 'requested_title'
);
SET @sql := IF(
    @has_requested_title = 0,
    'ALTER TABLE shortage_request ADD COLUMN requested_title VARCHAR(255) NULL AFTER requested_isbn',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_requested_publisher := (
    SELECT COUNT(*)
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'shortage_request'
       AND column_name = 'requested_publisher'
);
SET @sql := IF(
    @has_requested_publisher = 0,
    'ALTER TABLE shortage_request ADD COLUMN requested_publisher VARCHAR(150) NULL AFTER requested_title',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 收货地址软删除，避免历史订单引用被物理删除
SET @has_address_active := (
    SELECT COUNT(*)
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'customer_address'
       AND column_name = 'is_active'
);
SET @sql := IF(
    @has_address_active = 0,
    'ALTER TABLE customer_address ADD COLUMN is_active BOOLEAN NOT NULL DEFAULT TRUE AFTER is_default',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 缺书与订单明细、采购单的关联
SET @has_order_item := (
    SELECT COUNT(*)
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'shortage_request'
       AND column_name = 'order_item_id'
);
SET @sql := IF(
    @has_order_item = 0,
    'ALTER TABLE shortage_request ADD COLUMN order_item_id BIGINT UNSIGNED NULL AFTER customer_id',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_purchase_order := (
    SELECT COUNT(*)
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'shortage_request'
       AND column_name = 'purchase_order_id'
);
SET @sql := IF(
    @has_purchase_order = 0,
    'ALTER TABLE shortage_request ADD COLUMN purchase_order_id BIGINT UNSIGNED NULL AFTER supplier_id',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_allocated_quantity := (
    SELECT COUNT(*)
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'shortage_request'
       AND column_name = 'allocated_quantity'
);
SET @sql := IF(
    @has_allocated_quantity = 0,
    'ALTER TABLE shortage_request ADD COLUMN allocated_quantity INT UNSIGNED NOT NULL DEFAULT 0 AFTER requested_quantity',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_shortage_order_fk := (
    SELECT COUNT(*)
      FROM information_schema.table_constraints
     WHERE constraint_schema = DATABASE()
       AND table_name = 'shortage_request'
       AND constraint_name = 'fk_shortage_order_item'
);
SET @sql := IF(
    @has_shortage_order_fk = 0,
    'ALTER TABLE shortage_request ADD CONSTRAINT fk_shortage_order_item FOREIGN KEY (order_item_id) REFERENCES sales_order_item (order_item_id)',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_shortage_purchase_fk := (
    SELECT COUNT(*)
      FROM information_schema.table_constraints
     WHERE constraint_schema = DATABASE()
       AND table_name = 'shortage_request'
       AND constraint_name = 'fk_shortage_purchase_order'
);
SET @sql := IF(
    @has_shortage_purchase_fk = 0,
    'ALTER TABLE shortage_request ADD CONSTRAINT fk_shortage_purchase_order FOREIGN KEY (purchase_order_id) REFERENCES purchase_order (purchase_id)',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS app_session (
    session_id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    token_hash         CHAR(64) NOT NULL,
    csrf_token         CHAR(43) NOT NULL,
    principal_type     VARCHAR(16) NOT NULL,
    customer_id        BIGINT UNSIGNED NULL,
    staff_id           BIGINT UNSIGNED NULL,
    expires_at         DATETIME(6) NOT NULL,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    last_seen_at       DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (session_id),
    UNIQUE KEY uk_app_session_token (token_hash),
    KEY idx_app_session_expiry (expires_at),
    KEY idx_app_session_customer (customer_id),
    KEY idx_app_session_staff (staff_id),
    CONSTRAINT fk_app_session_customer
        FOREIGN KEY (customer_id) REFERENCES customer (customer_id)
        ON DELETE CASCADE,
    CONSTRAINT fk_app_session_staff
        FOREIGN KEY (staff_id) REFERENCES staff_user (staff_id)
        ON DELETE CASCADE,
    CONSTRAINT ck_app_session_principal
        CHECK (
            (principal_type = 'CUSTOMER'
                AND customer_id IS NOT NULL AND staff_id IS NULL)
            OR
            (principal_type = 'STAFF'
                AND staff_id IS NOT NULL AND customer_id IS NULL)
        )
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '登录会话';

CREATE TABLE IF NOT EXISTS refund (
    refund_id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    order_id           BIGINT UNSIGNED NOT NULL,
    idempotency_key    VARCHAR(64) NOT NULL,
    amount             DECIMAL(12, 2) NOT NULL,
    method             VARCHAR(30) NOT NULL DEFAULT 'ACCOUNT_STORE_CREDIT',
    status             VARCHAR(20) NOT NULL DEFAULT 'SUCCEEDED',
    reason             VARCHAR(500) NOT NULL,
    refunded_at        DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (refund_id),
    UNIQUE KEY uk_refund_idempotency (idempotency_key),
    KEY idx_refund_order (order_id, refunded_at),
    CONSTRAINT fk_refund_order
        FOREIGN KEY (order_id) REFERENCES sales_order (order_id),
    CONSTRAINT ck_refund_amount
        CHECK (amount >= 0),
    CONSTRAINT ck_refund_status
        CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '订单退款记录';

CREATE TABLE IF NOT EXISTS purchase_receipt (
    receipt_id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    purchase_id        BIGINT UNSIGNED NOT NULL,
    book_id            BIGINT UNSIGNED NOT NULL,
    location_id        BIGINT UNSIGNED NOT NULL,
    quantity           INT UNSIGNED NOT NULL,
    idempotency_key    VARCHAR(64) NOT NULL,
    received_at        DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (receipt_id),
    UNIQUE KEY uk_purchase_receipt_idempotency (idempotency_key),
    KEY idx_purchase_receipt_order (purchase_id, received_at),
    CONSTRAINT fk_purchase_receipt_order
        FOREIGN KEY (purchase_id) REFERENCES purchase_order (purchase_id),
    CONSTRAINT fk_purchase_receipt_book
        FOREIGN KEY (book_id) REFERENCES book (book_id),
    CONSTRAINT fk_purchase_receipt_location
        FOREIGN KEY (location_id) REFERENCES inventory_location (location_id),
    CONSTRAINT ck_purchase_receipt_quantity
        CHECK (quantity > 0)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '采购到货幂等记录';

DELIMITER //

DROP PROCEDURE IF EXISTS sp_cancel_sales_order//
CREATE PROCEDURE sp_cancel_sales_order(
    IN p_order_no VARCHAR(32),
    IN p_idempotency_key VARCHAR(64),
    IN p_reason VARCHAR(500)
)
proc: BEGIN
    DECLARE v_order_id BIGINT UNSIGNED;
    DECLARE v_customer_id BIGINT UNSIGNED;
    DECLARE v_status VARCHAR(24);
    DECLARE v_payment_status VARCHAR(24);
    DECLARE v_paid_amount DECIMAL(12, 2);
    DECLARE v_balance DECIMAL(12, 2);
    DECLARE v_refund_id BIGINT UNSIGNED;
    DECLARE v_reservation_id BIGINT UNSIGNED;
    DECLARE v_book_id BIGINT UNSIGNED;
    DECLARE v_location_id BIGINT UNSIGNED;
    DECLARE v_quantity INT UNSIGNED;
    DECLARE v_done INT DEFAULT 0;

    DECLARE reservation_cursor CURSOR FOR
        SELECT ir.reservation_id, ir.book_id, ir.location_id, ir.quantity
          FROM inventory_reservation AS ir
          JOIN sales_order_item AS soi
            ON soi.order_item_id = ir.order_item_id
         WHERE soi.order_id = v_order_id
           AND ir.status = 'ACTIVE'
           AND ir.quantity > 0;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_done = 1;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    IF p_idempotency_key IS NULL OR CHAR_LENGTH(p_idempotency_key) < 8 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cancellation idempotency key is required';
    END IF;

    SELECT customer_id
      INTO v_customer_id
      FROM sales_order
     WHERE order_no = p_order_no;
    IF v_customer_id IS NULL THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Sales order not found';
    END IF;

    START TRANSACTION;

    SELECT balance
      INTO v_balance
      FROM customer
     WHERE customer_id = v_customer_id
     FOR UPDATE;

    SELECT order_id, status, payment_status, paid_amount
      INTO v_order_id, v_status, v_payment_status, v_paid_amount
      FROM sales_order
     WHERE order_no = p_order_no
       AND customer_id = v_customer_id
     FOR UPDATE;

    IF v_status = 'CANCELLED' THEN
        COMMIT;
        LEAVE proc;
    END IF;

    IF v_status IN ('SHIPPED', 'COMPLETED')
       OR EXISTS (
           SELECT 1 FROM shipment
            WHERE order_id = v_order_id
              AND status IN ('SHIPPED', 'DELIVERED')
       )
       OR EXISTS (
           SELECT 1 FROM sales_order_item
            WHERE order_id = v_order_id
              AND shipped_quantity > 0
       )
    THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Shipped order cannot be cancelled';
    END IF;

    SELECT refund_id
      INTO v_refund_id
      FROM refund
     WHERE idempotency_key = p_idempotency_key
     LIMIT 1;
    IF v_refund_id IS NOT NULL THEN
        COMMIT;
        LEAVE proc;
    END IF;

    SET v_done = 0;
    OPEN reservation_cursor;
    release_loop: LOOP
        FETCH reservation_cursor
          INTO v_reservation_id, v_book_id, v_location_id, v_quantity;
        IF v_done = 1 THEN
            LEAVE release_loop;
        END IF;

        UPDATE inventory
           SET quantity_reserved = quantity_reserved - v_quantity
         WHERE book_id = v_book_id
           AND location_id = v_location_id
           AND quantity_reserved >= v_quantity;
        IF ROW_COUNT() <> 1 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'Reservation release failed';
        END IF;

        UPDATE inventory_reservation
           SET quantity = 0,
               status = 'RELEASED'
         WHERE reservation_id = v_reservation_id;
    END LOOP;
    CLOSE reservation_cursor;

    UPDATE sales_order_item
       SET reserved_quantity = 0
     WHERE order_id = v_order_id;

    UPDATE shortage_request AS sr
      JOIN sales_order_item AS soi
        ON soi.order_item_id = sr.order_item_id
       SET sr.status = 'CANCELLED',
           sr.purchase_order_id = NULL
     WHERE soi.order_id = v_order_id
       AND sr.status IN ('OPEN', 'ORDERED');

    IF v_paid_amount > 0 THEN
        INSERT INTO refund (
            order_id,
            idempotency_key,
            amount,
            method,
            status,
            reason
        )
        VALUES (
            v_order_id,
            p_idempotency_key,
            v_paid_amount,
            'ACCOUNT_STORE_CREDIT',
            'SUCCEEDED',
            COALESCE(NULLIF(p_reason, ''), '顾客取消订单')
        );

        UPDATE customer
           SET balance = balance + v_paid_amount
         WHERE customer_id = v_customer_id;

        INSERT INTO account_transaction (
            customer_id,
            order_id,
            txn_type,
            amount,
            balance_after,
            reference_no,
            description
        )
        VALUES (
            v_customer_id,
            v_order_id,
            'REFUND',
            v_paid_amount,
            v_balance + v_paid_amount,
            CONCAT('REF-', p_idempotency_key),
            CONCAT('取消订单退款 ', p_order_no)
        );

        UPDATE payment
           SET status = 'REFUNDED'
         WHERE order_id = v_order_id
           AND status = 'SUCCEEDED';
    END IF;

    UPDATE sales_order
       SET status = 'CANCELLED',
           payment_status = CASE
               WHEN v_paid_amount > 0 THEN 'REFUNDED'
               ELSE payment_status
           END,
           cancelled_at = CURRENT_TIMESTAMP(6),
           cancel_reason = COALESCE(NULLIF(p_reason, ''), '顾客取消订单')
     WHERE order_id = v_order_id;

    COMMIT;
END//

DROP PROCEDURE IF EXISTS sp_allocate_backorders_for_book//
CREATE PROCEDURE sp_allocate_backorders_for_book(
    IN p_book_id BIGINT UNSIGNED,
    IN p_location_id BIGINT UNSIGNED,
    IN p_max_quantity INT UNSIGNED
)
BEGIN
    DECLARE v_stock_left INT UNSIGNED DEFAULT 0;
    DECLARE v_shortage_id BIGINT UNSIGNED;
    DECLARE v_order_item_id BIGINT UNSIGNED;
    DECLARE v_requested_quantity INT UNSIGNED;
    DECLARE v_allocated_quantity INT UNSIGNED;
    DECLARE v_item_quantity INT UNSIGNED;
    DECLARE v_reserved_quantity INT UNSIGNED;
    DECLARE v_shipped_quantity INT UNSIGNED;
    DECLARE v_allocate INT UNSIGNED;
    DECLARE v_done INT DEFAULT 0;

    DECLARE shortage_cursor CURSOR FOR
        SELECT shortage_id, order_item_id, requested_quantity, allocated_quantity
          FROM shortage_request
         WHERE book_id = p_book_id
           AND source = 'BACKORDER'
           AND order_item_id IS NOT NULL
           AND status IN ('OPEN', 'ORDERED')
         ORDER BY registered_at, shortage_id
         FOR UPDATE;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_done = 1;

    SELECT LEAST(
               p_max_quantity,
               GREATEST(quantity_on_hand - quantity_reserved, 0)
           )
      INTO v_stock_left
      FROM inventory
     WHERE book_id = p_book_id
       AND location_id = p_location_id
     FOR UPDATE;

    SET v_done = 0;
    OPEN shortage_cursor;
    allocate_only_loop: LOOP
        FETCH shortage_cursor
          INTO v_shortage_id, v_order_item_id,
               v_requested_quantity, v_allocated_quantity;
        IF v_done = 1 OR COALESCE(v_stock_left, 0) = 0 THEN
            LEAVE allocate_only_loop;
        END IF;

        SELECT quantity, reserved_quantity, shipped_quantity
          INTO v_item_quantity, v_reserved_quantity, v_shipped_quantity
          FROM sales_order_item
         WHERE order_item_id = v_order_item_id
         FOR UPDATE;

        SET v_allocate = LEAST(
            v_stock_left,
            v_item_quantity - v_reserved_quantity - v_shipped_quantity,
            v_requested_quantity - v_allocated_quantity
        );

        IF v_allocate > 0 THEN
            UPDATE inventory
               SET quantity_reserved = quantity_reserved + v_allocate
             WHERE book_id = p_book_id
               AND location_id = p_location_id
               AND quantity_reserved + v_allocate <= quantity_on_hand;

            IF ROW_COUNT() <> 1 THEN
                SIGNAL SQLSTATE '45000'
                    SET MESSAGE_TEXT = 'Backorder allocation failed';
            END IF;

            INSERT INTO inventory_reservation (
                order_item_id,
                book_id,
                location_id,
                quantity,
                status
            )
            VALUES (
                v_order_item_id,
                p_book_id,
                p_location_id,
                v_allocate,
                'ACTIVE'
            )
            ON DUPLICATE KEY UPDATE
                quantity = IF(
                    inventory_reservation.status = 'ACTIVE',
                    inventory_reservation.quantity + VALUES(quantity),
                    VALUES(quantity)
                ),
                status = 'ACTIVE';

            UPDATE sales_order_item
               SET reserved_quantity = reserved_quantity + v_allocate
             WHERE order_item_id = v_order_item_id;

            UPDATE shortage_request
               SET allocated_quantity = allocated_quantity + v_allocate,
                   status = CASE
                       WHEN allocated_quantity + v_allocate >= requested_quantity
                       THEN 'FULFILLED'
                       ELSE status
                   END
             WHERE shortage_id = v_shortage_id;

            SET v_stock_left = v_stock_left - v_allocate;
        END IF;
    END LOOP;
    CLOSE shortage_cursor;

END//

DROP PROCEDURE IF EXISTS sp_receive_purchase_order_item//
CREATE PROCEDURE sp_receive_purchase_order_item(
    IN p_purchase_no VARCHAR(32),
    IN p_book_id BIGINT UNSIGNED,
    IN p_location_code VARCHAR(32),
    IN p_quantity INT UNSIGNED,
    IN p_operator_staff_id BIGINT UNSIGNED,
    IN p_idempotency_key VARCHAR(64)
)
proc: BEGIN
    DECLARE v_purchase_id BIGINT UNSIGNED;
    DECLARE v_purchase_status VARCHAR(24);
    DECLARE v_purchase_item_id BIGINT UNSIGNED;
    DECLARE v_ordered_quantity INT UNSIGNED;
    DECLARE v_received_quantity BIGINT UNSIGNED;
    DECLARE v_location_id BIGINT UNSIGNED;
    DECLARE v_receipt_id BIGINT UNSIGNED;
    DECLARE v_stock_left INT UNSIGNED;
    DECLARE v_shortage_id BIGINT UNSIGNED;
    DECLARE v_order_item_id BIGINT UNSIGNED;
    DECLARE v_requested_quantity INT UNSIGNED;
    DECLARE v_allocated_quantity INT UNSIGNED;
    DECLARE v_item_quantity INT UNSIGNED;
    DECLARE v_reserved_quantity INT UNSIGNED;
    DECLARE v_shipped_quantity INT UNSIGNED;
    DECLARE v_allocate INT UNSIGNED;
    DECLARE v_done INT DEFAULT 0;

    DECLARE shortage_cursor CURSOR FOR
        SELECT shortage_id, order_item_id, requested_quantity, allocated_quantity
          FROM shortage_request
         WHERE book_id = p_book_id
           AND source = 'BACKORDER'
           AND order_item_id IS NOT NULL
           AND status IN ('OPEN', 'ORDERED')
         ORDER BY registered_at, shortage_id
         FOR UPDATE;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_done = 1;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    IF p_quantity IS NULL OR p_quantity <= 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Received quantity must be positive';
    END IF;
    IF p_idempotency_key IS NULL OR CHAR_LENGTH(p_idempotency_key) < 8 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Receipt idempotency key is required';
    END IF;

    START TRANSACTION;

    SELECT receipt_id
      INTO v_receipt_id
      FROM purchase_receipt
     WHERE idempotency_key = p_idempotency_key
     LIMIT 1;
    IF v_receipt_id IS NOT NULL THEN
        SELECT location_id
          INTO v_location_id
          FROM inventory_location
         WHERE location_code = p_location_code;
        IF v_location_id IS NOT NULL THEN
            CALL sp_allocate_backorders_for_book(
                p_book_id,
                v_location_id,
                p_quantity
            );
        END IF;
        COMMIT;
        LEAVE proc;
    END IF;

    SELECT purchase_id, status
      INTO v_purchase_id, v_purchase_status
      FROM purchase_order
     WHERE purchase_no = p_purchase_no
     FOR UPDATE;
    IF v_purchase_id IS NULL OR v_purchase_status IN ('RECEIVED', 'CANCELLED') THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Purchase order cannot be received';
    END IF;

    SELECT purchase_item_id, quantity, received_quantity
      INTO v_purchase_item_id, v_ordered_quantity, v_received_quantity
      FROM purchase_order_item
     WHERE purchase_id = v_purchase_id
       AND book_id = p_book_id
     FOR UPDATE;
    IF v_purchase_item_id IS NULL THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Purchase item not found';
    END IF;
    IF p_quantity > v_ordered_quantity - v_received_quantity THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Received quantity exceeds ordered quantity';
    END IF;

    SELECT location_id
      INTO v_location_id
      FROM inventory_location
     WHERE location_code = p_location_code;
    IF v_location_id IS NULL THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Inventory location not found';
    END IF;

    INSERT INTO purchase_receipt (
        purchase_id,
        book_id,
        location_id,
        quantity,
        idempotency_key
    )
    VALUES (
        v_purchase_id,
        p_book_id,
        v_location_id,
        p_quantity,
        p_idempotency_key
    );

    INSERT INTO inventory (
        book_id,
        location_id,
        quantity_on_hand,
        quantity_reserved,
        min_stock
    )
    VALUES (p_book_id, v_location_id, 0, 0, 0)
    ON DUPLICATE KEY UPDATE book_id = VALUES(book_id);

    SELECT quantity_on_hand
      INTO v_stock_left
      FROM inventory
     WHERE book_id = p_book_id
       AND location_id = v_location_id
     FOR UPDATE;

    UPDATE inventory
       SET quantity_on_hand = quantity_on_hand + p_quantity
     WHERE book_id = p_book_id
       AND location_id = v_location_id;

    UPDATE purchase_order_item
       SET received_quantity = received_quantity + p_quantity
     WHERE purchase_item_id = v_purchase_item_id;

    INSERT INTO inventory_movement (
        book_id,
        location_id,
        movement_type,
        quantity_change,
        reference_type,
        reference_id,
        operator_staff_id,
        note
    )
    VALUES (
        p_book_id,
        v_location_id,
        'PURCHASE_IN',
        p_quantity,
        'PURCHASE_ORDER',
        v_purchase_id,
        p_operator_staff_id,
        CONCAT('采购到货 ', p_purchase_no)
    );

    SET v_stock_left = p_quantity;
    SET v_done = 0;
    OPEN shortage_cursor;
    allocate_loop: LOOP
        FETCH shortage_cursor
          INTO v_shortage_id, v_order_item_id,
               v_requested_quantity, v_allocated_quantity;
        IF v_done = 1 OR v_stock_left = 0 THEN
            LEAVE allocate_loop;
        END IF;

        SELECT quantity, reserved_quantity, shipped_quantity
          INTO v_item_quantity, v_reserved_quantity, v_shipped_quantity
          FROM sales_order_item
         WHERE order_item_id = v_order_item_id
         FOR UPDATE;

        SET v_allocate = LEAST(
            v_stock_left,
            v_item_quantity - v_reserved_quantity - v_shipped_quantity,
            v_requested_quantity - v_allocated_quantity
        );

        IF v_allocate > 0 THEN
            UPDATE inventory
               SET quantity_reserved = quantity_reserved + v_allocate
             WHERE book_id = p_book_id
               AND location_id = v_location_id
               AND quantity_reserved + v_allocate <= quantity_on_hand;

            IF ROW_COUNT() <> 1 THEN
                SIGNAL SQLSTATE '45000'
                    SET MESSAGE_TEXT = 'Backorder allocation failed';
            END IF;

            INSERT INTO inventory_reservation (
                order_item_id,
                book_id,
                location_id,
                quantity,
                status
            )
            VALUES (
                v_order_item_id,
                p_book_id,
                v_location_id,
                v_allocate,
                'ACTIVE'
            )
            ON DUPLICATE KEY UPDATE
                quantity = IF(
                    inventory_reservation.status = 'ACTIVE',
                    inventory_reservation.quantity + VALUES(quantity),
                    VALUES(quantity)
                ),
                status = 'ACTIVE';

            UPDATE sales_order_item
               SET reserved_quantity = reserved_quantity + v_allocate
             WHERE order_item_id = v_order_item_id;

            UPDATE shortage_request
               SET allocated_quantity = allocated_quantity + v_allocate,
                   status = CASE
                       WHEN allocated_quantity + v_allocate >= requested_quantity
                       THEN 'FULFILLED'
                       ELSE status
                   END
             WHERE shortage_id = v_shortage_id;

            SET v_stock_left = v_stock_left - v_allocate;
        END IF;
    END LOOP;
    CLOSE shortage_cursor;

    IF NOT EXISTS (
        SELECT 1
          FROM purchase_order_item
         WHERE purchase_id = v_purchase_id
           AND received_quantity < quantity
    ) THEN
        UPDATE purchase_order
           SET status = 'RECEIVED',
               completed_at = CURRENT_TIMESTAMP(6)
         WHERE purchase_id = v_purchase_id;

        UPDATE shortage_request
           SET allocated_quantity = requested_quantity,
               status = 'FULFILLED'
         WHERE purchase_order_id = v_purchase_id
           AND order_item_id IS NULL
           AND status IN ('OPEN', 'ORDERED');
    ELSE
        UPDATE purchase_order
           SET status = 'PARTIALLY_RECEIVED'
         WHERE purchase_id = v_purchase_id;
    END IF;

    COMMIT;
END//

DELIMITER ;
