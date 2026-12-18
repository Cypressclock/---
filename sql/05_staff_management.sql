-- 员工账号管理与审计
-- 可在已有数据库上重复执行。

USE online_bookstore;

SET @has_must_change := (
    SELECT COUNT(*)
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'staff_user'
       AND column_name = 'must_change_password'
);
SET @sql := IF(
    @has_must_change = 0,
    'ALTER TABLE staff_user ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE AFTER is_active',
    'DO 0'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_created_by := (
    SELECT COUNT(*)
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'staff_user'
       AND column_name = 'created_by_staff_id'
);
SET @sql := IF(
    @has_created_by = 0,
    'ALTER TABLE staff_user ADD COLUMN created_by_staff_id BIGINT UNSIGNED NULL AFTER must_change_password',
    'DO 0'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_last_login := (
    SELECT COUNT(*)
      FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'staff_user'
       AND column_name = 'last_login_at'
);
SET @sql := IF(
    @has_last_login = 0,
    'ALTER TABLE staff_user ADD COLUMN last_login_at DATETIME(6) NULL AFTER created_by_staff_id',
    'DO 0'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_creator_fk := (
    SELECT COUNT(*)
      FROM information_schema.table_constraints
     WHERE constraint_schema = DATABASE()
       AND table_name = 'staff_user'
       AND constraint_name = 'fk_staff_created_by'
);
SET @sql := IF(
    @has_creator_fk = 0,
    'ALTER TABLE staff_user ADD CONSTRAINT fk_staff_created_by FOREIGN KEY (created_by_staff_id) REFERENCES staff_user (staff_id)',
    'DO 0'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS staff_admin_audit (
    audit_id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    actor_staff_id     BIGINT UNSIGNED NOT NULL,
    target_staff_id    BIGINT UNSIGNED NOT NULL,
    action             VARCHAR(32) NOT NULL,
    detail             JSON NULL,
    created_at         DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (audit_id),
    KEY idx_staff_audit_target (target_staff_id, created_at),
    KEY idx_staff_audit_actor (actor_staff_id, created_at),
    CONSTRAINT fk_staff_audit_actor
        FOREIGN KEY (actor_staff_id) REFERENCES staff_user (staff_id),
    CONSTRAINT fk_staff_audit_target
        FOREIGN KEY (target_staff_id) REFERENCES staff_user (staff_id),
    CONSTRAINT ck_staff_audit_action
        CHECK (action IN (
            'CREATE',
            'SET_ACTIVE',
            'SET_ROLE',
            'RESET_PASSWORD',
            'CHANGE_PASSWORD'
        ))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '员工管理操作审计';
