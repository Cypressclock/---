-- 顾客用户管理与审计
-- 可在已有数据库上重复执行。

USE online_bookstore;

SET @has_customer_must_change := (
    SELECT COUNT(*)
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'customer'
       AND column_name = 'must_change_password'
);
SET @sql := IF(
    @has_customer_must_change = 0,
    'ALTER TABLE customer ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE AFTER password_hash',
    'DO 0'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS customer_admin_audit (
    audit_id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    actor_staff_id      BIGINT UNSIGNED NOT NULL,
    target_customer_id  BIGINT UNSIGNED NOT NULL,
    action              VARCHAR(32) NOT NULL,
    detail              JSON NULL,
    created_at          DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (audit_id),
    KEY idx_customer_audit_target (target_customer_id, created_at),
    KEY idx_customer_audit_actor (actor_staff_id, created_at),
    CONSTRAINT fk_customer_audit_actor
        FOREIGN KEY (actor_staff_id) REFERENCES staff_user (staff_id),
    CONSTRAINT fk_customer_audit_target
        FOREIGN KEY (target_customer_id) REFERENCES customer (customer_id),
    CONSTRAINT ck_customer_audit_action
        CHECK (action IN (
            'ADJUST_BALANCE',
            'SET_CREDIT_LEVEL',
            'SET_STATUS',
            'RESET_PASSWORD',
            'CHANGE_PASSWORD'
        ))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '顾客账号管理操作审计';
