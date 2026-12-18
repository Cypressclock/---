-- 网上书店管理系统：核心存储过程
-- 目标版本：MySQL 8.4 LTS / 兼容 MySQL 8.0
-- 本脚本可重复执行，不删除业务数据。

USE online_bookstore;

-- 修正早期版本中“已消耗预留必须仍大于零”的检查约束。
-- 已消耗或已释放的预留可以保留零数量作为历史状态。
ALTER TABLE inventory_reservation
    DROP CHECK ck_reservation_quantity,
    ADD CONSTRAINT ck_reservation_quantity
        CHECK (
            (status = 'ACTIVE' AND quantity > 0)
            OR (status IN ('CONSUMED', 'RELEASED') AND quantity >= 0)
        );

DELIMITER //

DROP PROCEDURE IF EXISTS sp_record_payment//
CREATE PROCEDURE sp_record_payment(
    IN p_order_no VARCHAR(32),
    IN p_amount DECIMAL(12, 2),
    IN p_method VARCHAR(20),
    IN p_idempotency_key VARCHAR(64),
    IN p_reference_no VARCHAR(64)
)
proc: BEGIN
    DECLARE v_order_id BIGINT UNSIGNED;
    DECLARE v_customer_id BIGINT UNSIGNED;
    DECLARE v_order_status VARCHAR(24);
    DECLARE v_payment_status VARCHAR(24);
    DECLARE v_payable_amount DECIMAL(12, 2);
    DECLARE v_paid_amount DECIMAL(12, 2);
    DECLARE v_balance DECIMAL(12, 2);
    DECLARE v_credit_level TINYINT UNSIGNED;
    DECLARE v_allow_credit BOOLEAN;
    DECLARE v_credit_limit DECIMAL(12, 2);
    DECLARE v_new_balance DECIMAL(12, 2);
    DECLARE v_payment_id BIGINT UNSIGNED;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    IF p_amount IS NULL OR p_amount <= 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Payment amount must be positive';
    END IF;

    IF p_method NOT IN ('CASH', 'CARD', 'ONLINE', 'TRANSFER', 'ACCOUNT') THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Unsupported payment method';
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

    SELECT c.balance, c.credit_level, cp.allow_credit, cp.credit_limit
      INTO v_balance, v_credit_level, v_allow_credit, v_credit_limit
      FROM customer AS c
      JOIN credit_policy AS cp
        ON cp.credit_level = c.credit_level
     WHERE c.customer_id = v_customer_id
     FOR UPDATE;

    SELECT order_id, status, payment_status, payable_amount, paid_amount
      INTO v_order_id, v_order_status, v_payment_status,
           v_payable_amount, v_paid_amount
      FROM sales_order
     WHERE customer_id = v_customer_id
       AND order_no = p_order_no
     FOR UPDATE;

    IF v_order_status = 'CANCELLED' THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cancelled order cannot be paid';
    END IF;

    SELECT payment_id
      INTO v_payment_id
      FROM payment
     WHERE idempotency_key = p_idempotency_key
     LIMIT 1;

    IF v_payment_id IS NOT NULL THEN
        COMMIT;
        LEAVE proc;
    END IF;

    IF p_amount > v_payable_amount - v_paid_amount THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Payment exceeds remaining payable amount';
    END IF;

    IF p_method = 'ACCOUNT' THEN
        SET v_new_balance = v_balance - p_amount;
        IF (NOT v_allow_credit AND v_new_balance < 0)
           OR (v_allow_credit
               AND v_credit_limit IS NOT NULL
               AND v_new_balance < -v_credit_limit)
        THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'Credit limit exceeded';
        END IF;

        UPDATE customer
           SET balance = v_new_balance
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
            'PAYMENT',
            -p_amount,
            v_new_balance,
            p_reference_no,
            CONCAT('订单付款 ', p_order_no)
        );
    END IF;

    INSERT INTO payment (
        order_id,
        idempotency_key,
        amount,
        method,
        status,
        paid_at
    )
    VALUES (
        v_order_id,
        p_idempotency_key,
        p_amount,
        p_method,
        'SUCCEEDED',
        CURRENT_TIMESTAMP(6)
    );

    UPDATE sales_order
       SET paid_amount = paid_amount + p_amount,
           payment_status = CASE
               WHEN paid_amount + p_amount >= payable_amount THEN 'PAID'
               WHEN paid_amount + p_amount > 0 THEN 'PARTIALLY_PAID'
               ELSE payment_status
           END
     WHERE order_id = v_order_id;

    COMMIT;
END//

DROP PROCEDURE IF EXISTS sp_receive_purchase_order_item//
CREATE PROCEDURE sp_receive_purchase_order_item(
    IN p_purchase_no VARCHAR(32),
    IN p_book_id BIGINT UNSIGNED,
    IN p_location_code VARCHAR(32),
    IN p_quantity INT UNSIGNED,
    IN p_operator_staff_id BIGINT UNSIGNED
)
proc: BEGIN
    DECLARE v_purchase_id BIGINT UNSIGNED;
    DECLARE v_purchase_status VARCHAR(24);
    DECLARE v_purchase_item_id BIGINT UNSIGNED;
    DECLARE v_ordered_quantity INT UNSIGNED;
    DECLARE v_received_quantity INT UNSIGNED;
    DECLARE v_location_id BIGINT UNSIGNED;
    DECLARE v_remaining BIGINT UNSIGNED;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    IF p_quantity IS NULL OR p_quantity <= 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Received quantity must be positive';
    END IF;

    START TRANSACTION;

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
      INTO v_remaining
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
    ELSE
        UPDATE purchase_order
           SET status = 'PARTIALLY_RECEIVED'
         WHERE purchase_id = v_purchase_id;
    END IF;

    COMMIT;
END//

DELIMITER ;
