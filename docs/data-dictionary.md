# 网上书店管理系统数据字典

文档版本：0.1（本地草稿）  
对应需求：[需求规格说明书 v0.1](requirements.md)  
对应结构：[01_schema.sql](../sql/01_schema.sql)  
数据库：MySQL 8.4 LTS  
字符集/排序规则：`utf8mb4` / `utf8mb4_0900_ai_ci`

## 1. 约定

- 所有主键使用 `BIGINT UNSIGNED AUTO_INCREMENT`，业务单据号另设唯一字段。
- 所有金额使用 `DECIMAL`，不使用浮点数。
- `DECIMAL(12,2)` 表示最大约一百亿元、保留两位小数。
- `created_at` 和 `updated_at` 使用微秒精度时间戳；有特殊业务时间时另设字段。
- `BOOLEAN` 在 MySQL 中实际为 `TINYINT(1)`。
- 外键默认使用 `RESTRICT`；从属明细对主单据使用 `CASCADE` 仅用于结构性明细。
- 状态字段使用 `VARCHAR + CHECK` 或 `ENUM`。本文列出的状态值是数据库允许的完整集合。

## 2. 表清单

| 表名 | 中文名称 | 主要用途 | 主责需求 |
|---|---|---|---|
| `credit_policy` | 信用策略 | 配置五级信用折扣与透支额度 | REQ-CUS-002 |
| `publisher` | 出版社 | 保存出版社信息 | REQ-CAT-004 |
| `book_series` | 丛书 | 对多本图书进行丛书归类 | REQ-CAT-004 |
| `author` | 作者 | 保存作者信息 | REQ-CAT-002 |
| `book` | 图书 | 书目录及价格等主数据 | REQ-CAT-001 |
| `book_author` | 图书作者 | 保存作者顺序的多对多关系 | REQ-CAT-002 |
| `keyword` | 关键词 | 关键词主数据 | REQ-CAT-003 |
| `book_keyword` | 图书关键词 | 保存关键词顺序的多对多关系 | REQ-CAT-003 |
| `customer` | 顾客 | 登录、账户和信用信息 | REQ-AUTH-001、REQ-CUS-002 |
| `customer_address` | 顾客地址 | 保存多个收货地址 | REQ-CUS-001 |
| `staff_user` | 员工账户 | 书店内部用户和主角色 | REQ-SEC-001 |
| `app_session` | 登录会话 | 保存令牌散列、CSRF 和账号主体 | REQ-SEC-001 |
| `staff_admin_audit` | 员工管理审计 | 记录员工创建、角色、状态和密码操作 | REQ-AUTH-003 |
| `customer_admin_audit` | 顾客管理审计 | 记录余额、信用、状态和密码管理操作 | REQ-AUTH-004 |
| `supplier` | 供应商 | 供应商主数据 | REQ-SUP-001 |
| `book_supplier` | 图书供应商 | 图书与供应商的供货关系 | REQ-SUP-001 |
| `inventory_location` | 库存地点 | 仓库、书架或库区 | REQ-INV-001 |
| `inventory` | 库存 | 每个图书和地点的在库量、预留量 | REQ-INV-001 |
| `shortage_request` | 缺书登记 | 手工、库存不足和顾客缺书记录 | REQ-SHO-001、REQ-SHO-002 |
| `purchase_order` | 采购单 | 向供应商采购的主单 | REQ-PUR-001 |
| `purchase_order_item` | 采购明细 | 每本采购图书的数量、价格和到货量 | REQ-PUR-001、REQ-PUR-002 |
| `purchase_receipt` | 采购到货 | 保存到货批次和幂等键 | REQ-PUR-002 |
| `sales_order` | 销售订单 | 顾客订单主单及金额汇总 | REQ-ORD-001、REQ-PAY-001 |
| `sales_order_item` | 订单明细 | 订单图书、数量和已发数量 | REQ-ORD-001、REQ-ORD-002 |
| `inventory_reservation` | 库存预留 | 将可用库存分配给订单明细 | REQ-ORD-003 |
| `payment` | 付款记录 | 保存订单付款及幂等控制 | REQ-PAY-001 |
| `account_transaction` | 账户流水 | 保存余额变动及变动后余额 | REQ-PAY-001 |
| `refund` | 退款记录 | 保存取消订单的退款金额和幂等键 | REQ-ORD-004 |
| `inventory_movement` | 库存流水 | 保存入库、出库、退货和调整 | REQ-PUR-002、REQ-SHIP-001 |
| `shipment` | 发货单 | 一次发货批次及地址快照 | REQ-SHIP-001、REQ-QRY-002 |
| `shipment_item` | 发货明细 | 每个发货批次的图书数量 | REQ-SHIP-001 |

## 3. 公共字段

除另有说明外，主数据表包含：

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `created_at` | `DATETIME(6)` | `NOT NULL DEFAULT CURRENT_TIMESTAMP(6)` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL DEFAULT ... ON UPDATE ...` | 最后修改时间 |

结构性明细表通常只有 `created_at`。流水和业务单据使用业务发生时间字段。

## 4. 图书目录域

### 4.1 `credit_policy`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `credit_level` | `TINYINT UNSIGNED` | PK；`1..5` | 信用等级 |
| `level_name` | `VARCHAR(30)` | `NOT NULL` | 等级名称 |
| `discount_rate` | `DECIMAL(5,4)` | `NOT NULL`；`0..1` | 折扣率，如 `0.9000` 表示九折 |
| `allow_credit` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | 是否允许先发货后付款 |
| `credit_limit` | `DECIMAL(12,2)` | 可空；非负 | 最大透支额度；`NULL` 表示不设上限 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

初始数据：

| 等级 | 折扣率 | 是否可透支 | 额度 |
|---|---:|---|---:|
| 1 | 0.9000 | 否 | 0.00 |
| 2 | 0.8500 | 否 | 0.00 |
| 3 | 0.8500 | 是 | 500.00 |
| 4 | 0.8000 | 是 | 2000.00 |
| 5 | 0.7500 | 是 | 不限 |

指导书的“一级为 10% 的折扣”在数据库中保存为实际支付比例 `0.9000`，避免“折扣率”一词产生歧义。

### 4.2 `publisher`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `publisher_id` | `BIGINT UNSIGNED` | PK | 出版社 ID |
| `publisher_code` | `VARCHAR(32)` | `NOT NULL UNIQUE` | 出版社编码 |
| `publisher_name` | `VARCHAR(150)` | `NOT NULL UNIQUE` | 出版社名称 |
| `contact_name` | `VARCHAR(80)` | 可空 | 联系人 |
| `phone` | `VARCHAR(30)` | 可空 | 联系电话 |
| `email` | `VARCHAR(254)` | 可空 | 电子邮箱 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

### 4.3 `book_series`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `series_id` | `BIGINT UNSIGNED` | PK | 丛书 ID |
| `series_code` | `VARCHAR(40)` | `NOT NULL UNIQUE` | 丛书编码 |
| `series_name` | `VARCHAR(150)` | `NOT NULL` | 丛书名称 |
| `description` | `VARCHAR(1000)` | 可空 | 丛书说明 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

### 4.4 `author`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `author_id` | `BIGINT UNSIGNED` | PK | 作者 ID |
| `author_name` | `VARCHAR(120)` | `NOT NULL` | 作者名称 |
| `biography` | `TEXT` | 可空 | 作者简介 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

作者名称不设全局唯一约束，以支持同名作者；由后台录入时人工去重。

### 4.5 `book`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `book_id` | `BIGINT UNSIGNED` | PK | 图书 ID |
| `isbn` | `VARCHAR(20)` | `NOT NULL UNIQUE` | ISBN 或书店唯一书号 |
| `title` | `VARCHAR(255)` | `NOT NULL`；索引 | 书名 |
| `publisher_id` | `BIGINT UNSIGNED` | FK → `publisher` | 出版社 |
| `series_id` | `BIGINT UNSIGNED` | FK → `book_series`；可空 | 所属丛书 |
| `price` | `DECIMAL(10,2)` | `NOT NULL`；`>= 0` | 当前目录价格 |
| `publication_date` | `DATE` | 可空 | 出版日期 |
| `table_of_contents` | `TEXT` | 可空 | 目录摘要或链接说明 |
| `cover_url` | `VARCHAR(1024)` | 可空 | 封面地址 |
| `status` | `VARCHAR(20)` | `ON_SALE/OFF_SALE/PREORDER` | 销售状态 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

### 4.6 `book_author`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `book_id` | `BIGINT UNSIGNED` | PK 组成；FK → `book` | 图书 |
| `author_order` | `TINYINT UNSIGNED` | PK 组成；`1..4` | 作者顺序 |
| `author_id` | `BIGINT UNSIGNED` | FK → `author` | 作者 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |

约束：

- 主键为 `(book_id, author_order)`。
- `(book_id, author_id)` 唯一，防止同一作者重复关联同一图书。
- 插入触发器拒绝第 5 位作者。

### 4.7 `keyword`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `keyword_id` | `BIGINT UNSIGNED` | PK | 关键词 ID |
| `keyword_text` | `VARCHAR(50)` | `NOT NULL UNIQUE` | 关键词文本 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |

### 4.8 `book_keyword`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `book_id` | `BIGINT UNSIGNED` | PK 组成；FK → `book` | 图书 |
| `keyword_order` | `TINYINT UNSIGNED` | PK 组成；`1..10` | 关键词顺序 |
| `keyword_id` | `BIGINT UNSIGNED` | FK → `keyword` | 关键词 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |

约束：

- 主键为 `(book_id, keyword_order)`。
- `(book_id, keyword_id)` 唯一，防止同一图书重复关联同一关键词。
- 插入触发器拒绝第 11 个关键词。

## 5. 客户与内部用户域

### 5.1 `customer`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `customer_id` | `BIGINT UNSIGNED` | PK | 顾客 ID，即业务中的网上 ID |
| `login_name` | `VARCHAR(64)` | `NOT NULL UNIQUE` | 登录名 |
| `password_hash` | `VARCHAR(255)` | `NOT NULL` | 强散列后的口令 |
| `must_change_password` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | 是否必须先修改密码 |
| `display_name` | `VARCHAR(80)` | `NOT NULL` | 顾客名称或昵称 |
| `email` | `VARCHAR(254)` | 唯一；可空 | 邮箱 |
| `phone` | `VARCHAR(30)` | 可空 | 电话 |
| `credit_level` | `TINYINT UNSIGNED` | FK → `credit_policy` | 当前信用等级 |
| `balance` | `DECIMAL(12,2)` | `NOT NULL DEFAULT 0` | 账户余额，负数表示已用信用额度 |
| `status` | `VARCHAR(20)` | `ACTIVE/BLOCKED/CLOSED` | 顾客状态 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 注册时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

### 5.2 `customer_address`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `address_id` | `BIGINT UNSIGNED` | PK | 地址 ID |
| `customer_id` | `BIGINT UNSIGNED` | FK → `customer` | 所属顾客 |
| `receiver_name` | `VARCHAR(80)` | `NOT NULL` | 收货人 |
| `receiver_phone` | `VARCHAR(30)` | `NOT NULL` | 收货电话 |
| `province` | `VARCHAR(60)` | `NOT NULL` | 省或直辖市 |
| `city` | `VARCHAR(60)` | `NOT NULL` | 城市 |
| `district` | `VARCHAR(60)` | 可空 | 区县 |
| `address_line` | `VARCHAR(300)` | `NOT NULL` | 详细地址 |
| `is_default` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | 是否默认地址 |
| `is_active` | `BOOLEAN` | `NOT NULL DEFAULT TRUE` | 是否有效；删除地址时软置为 FALSE |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

“每位顾客最多一个默认地址”由服务层事务维护；MySQL 普通唯一索引不能直接表达带条件的唯一约束。删除地址采用软删除，保留历史订单可追溯性。

### 5.3 `staff_user`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `staff_id` | `BIGINT UNSIGNED` | PK | 员工 ID |
| `username` | `VARCHAR(64)` | `NOT NULL UNIQUE` | 内部登录名 |
| `password_hash` | `VARCHAR(255)` | `NOT NULL` | 强散列后的口令 |
| `full_name` | `VARCHAR(80)` | `NOT NULL` | 员工姓名 |
| `role_code` | `VARCHAR(20)` | `ADMIN/CATALOG/PURCHASE/SALES/WAREHOUSE` | 第一版主角色 |
| `is_active` | `BOOLEAN` | `NOT NULL DEFAULT TRUE` | 是否可登录 |
| `must_change_password` | `BOOLEAN` | `NOT NULL DEFAULT FALSE` | 是否必须先修改密码 |
| `created_by_staff_id` | `BIGINT UNSIGNED` | FK → `staff_user`；可空 | 创建该账号的管理员 |
| `last_login_at` | `DATETIME(6)` | 可空 | 最近一次登录时间 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

第一版一个员工只有一个主角色；如果课程要求一人多角色，再拆为员工角色多对多表。

### 5.4 `app_session`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `session_id` | `BIGINT UNSIGNED` | PK | 会话主键 |
| `token_hash` | `CHAR(64)` | 唯一 | 会话令牌的 SHA-256 散列 |
| `csrf_token` | `CHAR(43)` | `NOT NULL` | 写操作 CSRF Token |
| `principal_type` | `VARCHAR(16)` | `CUSTOMER/STAFF` | 主体类型 |
| `customer_id` | `BIGINT UNSIGNED` | FK；可空 | 顾客主体 |
| `staff_id` | `BIGINT UNSIGNED` | FK；可空 | 员工主体 |
| `expires_at` | `DATETIME(6)` | `NOT NULL` | 过期时间 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `last_seen_at` | `DATETIME(6)` | `NOT NULL` | 最后访问时间 |

表级约束保证顾客会话和员工会话只能二选一。

### 5.5 `staff_admin_audit`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `audit_id` | `BIGINT UNSIGNED` | PK | 审计 ID |
| `actor_staff_id` | `BIGINT UNSIGNED` | FK → `staff_user` | 操作员工 |
| `target_staff_id` | `BIGINT UNSIGNED` | FK → `staff_user` | 被操作员工 |
| `action` | `VARCHAR(32)` | 受 CHECK 约束 | 创建、状态、角色、重置或修改密码 |
| `detail` | `JSON` | 可空 | 操作补充信息 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 操作时间 |

### 5.6 `customer_admin_audit`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `audit_id` | `BIGINT UNSIGNED` | PK | 审计 ID |
| `actor_staff_id` | `BIGINT UNSIGNED` | FK → `staff_user` | 操作员工 |
| `target_customer_id` | `BIGINT UNSIGNED` | FK → `customer` | 被管理顾客 |
| `action` | `VARCHAR(32)` | 受 CHECK 约束 | 余额、信用、状态和密码操作 |
| `detail` | `JSON` | 可空 | 操作补充信息 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 操作时间 |

## 6. 供应商与库存域

### 6.1 `supplier`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `supplier_id` | `BIGINT UNSIGNED` | PK | 供应商 ID |
| `supplier_code` | `VARCHAR(32)` | `NOT NULL UNIQUE` | 供应商编码 |
| `supplier_name` | `VARCHAR(150)` | `NOT NULL UNIQUE` | 供应商名称 |
| `contact_name` | `VARCHAR(80)` | 可空 | 联系人 |
| `phone` | `VARCHAR(30)` | 可空 | 电话 |
| `email` | `VARCHAR(254)` | 可空 | 邮箱 |
| `address_line` | `VARCHAR(300)` | 可空 | 地址 |
| `status` | `VARCHAR(20)` | `ACTIVE/INACTIVE` | 合作状态 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

### 6.2 `book_supplier`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `book_id` | `BIGINT UNSIGNED` | PK 组成；FK → `book` | 图书 |
| `supplier_id` | `BIGINT UNSIGNED` | PK 组成；FK → `supplier` | 供应商 |
| `supplier_book_code` | `VARCHAR(64)` | 可空 | 供应商侧书号 |
| `purchase_price` | `DECIMAL(10,2)` | `>= 0`；可空 | 最近维护的参考采购价 |
| `lead_time_days` | `SMALLINT UNSIGNED` | 可空 | 预计供货天数 |
| `is_active` | `BOOLEAN` | `NOT NULL DEFAULT TRUE` | 当前是否可供货 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

### 6.3 `inventory_location`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `location_id` | `BIGINT UNSIGNED` | PK | 库存地点 ID |
| `location_code` | `VARCHAR(32)` | `NOT NULL UNIQUE` | 地点编码 |
| `location_name` | `VARCHAR(100)` | `NOT NULL` | 地点名称 |
| `description` | `VARCHAR(500)` | 可空 | 地点说明 |
| `is_active` | `BOOLEAN` | `NOT NULL DEFAULT TRUE` | 是否可用 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

### 6.4 `inventory`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `book_id` | `BIGINT UNSIGNED` | PK 组成；FK → `book` | 图书 |
| `location_id` | `BIGINT UNSIGNED` | PK 组成；FK → `inventory_location` | 库存地点 |
| `quantity_on_hand` | `INT UNSIGNED` | `NOT NULL DEFAULT 0` | 实际在库数量 |
| `quantity_reserved` | `INT UNSIGNED` | `NOT NULL DEFAULT 0` | 已为订单预留数量 |
| `min_stock` | `INT UNSIGNED` | `NOT NULL DEFAULT 0` | 该地点最低库存量 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 最后变动时间 |

表级约束：`quantity_reserved <= quantity_on_hand`。  
可用库存派生值为 `quantity_on_hand - quantity_reserved`，不重复存储。

## 7. 缺书与采购域

### 7.1 `shortage_request`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `shortage_id` | `BIGINT UNSIGNED` | PK | 缺书记录 ID |
| `book_id` | `BIGINT UNSIGNED` | FK → `book`；可空 | 缺书图书；目录外询价时为空 |
| `customer_id` | `BIGINT UNSIGNED` | FK → `customer`；可空 | 发起请求的顾客 |
| `requested_isbn` | `VARCHAR(20)` | 可空 | 目录外图书 ISBN |
| `requested_title` | `VARCHAR(255)` | 可空 | 目录外图书书名 |
| `requested_publisher` | `VARCHAR(150)` | 可空 | 目录外图书出版社 |
| `supplier_id` | `BIGINT UNSIGNED` | FK → `supplier`；可空 | 建议供应商 |
| `source` | `VARCHAR(20)` | `MANUAL/LOW_STOCK/CUSTOMER/BACKORDER` | 来源 |
| `requested_quantity` | `INT UNSIGNED` | `> 0` | 需求数量 |
| `status` | `VARCHAR(20)` | `OPEN/ORDERED/FULFILLED/CANCELLED` | 处理状态 |
| `note` | `VARCHAR(500)` | 可空 | 备注 |
| `registered_at` | `DATETIME(6)` | `NOT NULL` | 登记时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |
| `order_item_id` | `BIGINT UNSIGNED` | FK → `sales_order_item`；可空 | 关联缺货订单明细 |
| `purchase_order_id` | `BIGINT UNSIGNED` | FK → `purchase_order`；可空 | 已生成的采购单 |
| `allocated_quantity` | `INT UNSIGNED` | `NOT NULL DEFAULT 0` | 已重新分配给订单的数量 |

建议在服务层为相同“图书 + 来源 + 顾客”的开放记录执行合并；不得直接覆盖已有数量而不留审计说明。

### 7.2 `purchase_order`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `purchase_id` | `BIGINT UNSIGNED` | PK | 采购单 ID |
| `purchase_no` | `VARCHAR(32)` | `NOT NULL UNIQUE` | 采购单号 |
| `supplier_id` | `BIGINT UNSIGNED` | FK → `supplier` | 供应商 |
| `status` | `VARCHAR(24)` | `DRAFT/ORDERED/PARTIALLY_RECEIVED/RECEIVED/CANCELLED` | 采购状态 |
| `ordered_at` | `DATETIME(6)` | 可空 | 下达采购时间 |
| `expected_at` | `DATETIME(6)` | 可空 | 预计到货时间 |
| `completed_at` | `DATETIME(6)` | 可空 | 全部到货或关闭时间 |
| `note` | `VARCHAR(500)` | 可空 | 备注 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

### 7.3 `purchase_order_item`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `purchase_item_id` | `BIGINT UNSIGNED` | PK | 采购明细 ID |
| `purchase_id` | `BIGINT UNSIGNED` | FK → `purchase_order` | 采购单 |
| `book_id` | `BIGINT UNSIGNED` | FK → `book` | 图书 |
| `quantity` | `INT UNSIGNED` | `> 0` | 采购数量 |
| `unit_cost` | `DECIMAL(10,2)` | `NOT NULL`；`>= 0` | 单位采购价 |
| `received_quantity` | `INT UNSIGNED` | `NOT NULL DEFAULT 0`；`<= quantity` | 累计到货量 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

`(purchase_id, book_id)` 唯一，一张采购单中同一本书只使用一条明细；需要不同交期时应拆成不同采购单。

### 7.4 `purchase_receipt`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `receipt_id` | `BIGINT UNSIGNED` | PK | 到货记录 ID |
| `purchase_id` | `BIGINT UNSIGNED` | FK → `purchase_order` | 采购单 |
| `book_id` | `BIGINT UNSIGNED` | FK → `book` | 图书 |
| `location_id` | `BIGINT UNSIGNED` | FK → `inventory_location` | 入库地点 |
| `quantity` | `INT UNSIGNED` | `> 0` | 本次到货数量 |
| `idempotency_key` | `VARCHAR(64)` | `NOT NULL UNIQUE` | 防止重复到货 |
| `received_at` | `DATETIME(6)` | `NOT NULL` | 到货时间 |

## 8. 销售订单与账户域

### 8.1 `sales_order`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `order_id` | `BIGINT UNSIGNED` | PK | 订单 ID |
| `order_no` | `VARCHAR(32)` | `NOT NULL UNIQUE` | 订单号 |
| `customer_id` | `BIGINT UNSIGNED` | FK → `customer` | 下单顾客 |
| `shipping_address_id` | `BIGINT UNSIGNED` | FK → `customer_address` | 原收货地址 |
| `status` | `VARCHAR(24)` | `CREATED/CONFIRMED/PARTIALLY_SHIPPED/SHIPPED/COMPLETED/CANCELLED` | 订单状态 |
| `payment_status` | `VARCHAR(24)` | `UNPAID/PARTIALLY_PAID/PAID/REFUNDED` | 付款状态 |
| `discount_rate` | `DECIMAL(5,4)` | `NOT NULL`；`0..1` | 下单时的折扣快照 |
| `subtotal_amount` | `DECIMAL(12,2)` | `NOT NULL`；`>= 0` | 折扣前金额 |
| `discount_amount` | `DECIMAL(12,2)` | `NOT NULL`；`>= 0` | 优惠金额 |
| `payable_amount` | `DECIMAL(12,2)` | `NOT NULL`；`>= 0` | 应付金额 |
| `paid_amount` | `DECIMAL(12,2)` | `NOT NULL DEFAULT 0`；`>= 0` | 累计实付金额 |
| `cancelled_at` | `DATETIME(6)` | 可空 | 取消时间 |
| `cancel_reason` | `VARCHAR(500)` | 可空 | 取消原因 |
| `ordered_at` | `DATETIME(6)` | `NOT NULL` | 下单时间 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

表级约束：`payable_amount = subtotal_amount - discount_amount`。  
订单是否可发货还需结合顾客余额和信用策略判断，不只是看订单状态。

### 8.2 `sales_order_item`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `order_item_id` | `BIGINT UNSIGNED` | PK | 订单明细 ID |
| `order_id` | `BIGINT UNSIGNED` | FK → `sales_order` | 订单 |
| `book_id` | `BIGINT UNSIGNED` | FK → `book` | 图书 |
| `quantity` | `INT UNSIGNED` | `> 0` | 订购数量 |
| `unit_price` | `DECIMAL(10,2)` | `NOT NULL`；`>= 0` | 下单时目录单价 |
| `discount_rate` | `DECIMAL(5,4)` | `NOT NULL`；`0..1` | 下单时明细折扣 |
| `line_amount` | `DECIMAL(12,2)` | `NOT NULL`；`>= 0` | 优惠后行金额 |
| `reserved_quantity` | `INT UNSIGNED` | `NOT NULL DEFAULT 0` | 当前有效预留数量 |
| `shipped_quantity` | `INT UNSIGNED` | `NOT NULL DEFAULT 0` | 累计已发数量 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

约束：

- `(order_id, book_id)` 唯一；同一订单合并同一图书数量。
- `reserved_quantity + shipped_quantity <= quantity`。

### 8.3 `inventory_reservation`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `reservation_id` | `BIGINT UNSIGNED` | PK | 预留 ID |
| `order_item_id` | `BIGINT UNSIGNED` | FK → `sales_order_item` | 订单明细 |
| `book_id` | `BIGINT UNSIGNED` | 复合 FK 组成 | 图书，需与库存一致 |
| `location_id` | `BIGINT UNSIGNED` | 复合 FK 组成 | 库存地点 |
| `quantity` | `INT UNSIGNED` | 有效预留 `> 0`；已消耗或已释放可为 `0` | 当前地点预留量 |
| `status` | `VARCHAR(16)` | `ACTIVE/CONSUMED/RELEASED` | 预留状态 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

约束：

- `(book_id, location_id)` 复合 FK → `inventory`。
- `(order_item_id, book_id, location_id)` 唯一。
- 预留记录中的 `book_id` 必须与订单明细一致，由存储过程校验。

### 8.4 `payment`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `payment_id` | `BIGINT UNSIGNED` | PK | 付款 ID |
| `order_id` | `BIGINT UNSIGNED` | FK → `sales_order` | 订单 |
| `idempotency_key` | `VARCHAR(64)` | `NOT NULL UNIQUE` | 防止重复付款 |
| `amount` | `DECIMAL(12,2)` | `NOT NULL`；`> 0` | 本次付款额 |
| `method` | `VARCHAR(20)` | `CASH/CARD/ONLINE/TRANSFER/ACCOUNT` | 付款方式；`ACCOUNT` 表示使用账户余额 |
| `status` | `VARCHAR(20)` | `PENDING/SUCCEEDED/FAILED/REFUNDED` | 付款状态 |
| `external_reference` | `VARCHAR(128)` | 可空 | 外部支付流水号 |
| `paid_at` | `DATETIME(6)` | 可空 | 成功付款时间 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

### 8.5 `account_transaction`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `account_txn_id` | `BIGINT UNSIGNED` | PK | 账户流水 ID |
| `customer_id` | `BIGINT UNSIGNED` | FK → `customer` | 顾客 |
| `order_id` | `BIGINT UNSIGNED` | FK → `sales_order`；可空 | 关联订单 |
| `txn_type` | `VARCHAR(20)` | `RECHARGE/PAYMENT/REFUND/ADJUSTMENT` | 变动类型 |
| `amount` | `DECIMAL(12,2)` | `NOT NULL`；不能为 0 | 正数增加余额，负数减少余额 |
| `balance_after` | `DECIMAL(12,2)` | `NOT NULL` | 本次变动后的余额 |
| `reference_no` | `VARCHAR(64)` | `NOT NULL UNIQUE` | 幂等业务流水号 |
| `description` | `VARCHAR(500)` | 可空 | 说明 |
| `occurred_at` | `DATETIME(6)` | `NOT NULL` | 发生时间 |

### 8.6 `refund`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `refund_id` | `BIGINT UNSIGNED` | PK | 退款 ID |
| `order_id` | `BIGINT UNSIGNED` | FK → `sales_order` | 关联订单 |
| `idempotency_key` | `VARCHAR(64)` | `NOT NULL UNIQUE` | 防止重复退款 |
| `amount` | `DECIMAL(12,2)` | `>= 0` | 退款金额 |
| `method` | `VARCHAR(30)` | 默认 `ACCOUNT_STORE_CREDIT` | 退回账户余额 |
| `status` | `VARCHAR(20)` | `PENDING/SUCCEEDED/FAILED` | 退款状态 |
| `reason` | `VARCHAR(500)` | `NOT NULL` | 取消和退款原因 |
| `refunded_at` | `DATETIME(6)` | `NOT NULL` | 退款时间 |

## 9. 发货与库存流水域

### 9.1 `shipment`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `shipment_id` | `BIGINT UNSIGNED` | PK | 发货单 ID |
| `order_id` | `BIGINT UNSIGNED` | FK → `sales_order` | 订单 |
| `shipment_no` | `VARCHAR(32)` | `NOT NULL UNIQUE` | 发货单号 |
| `receiver_name` | `VARCHAR(80)` | `NOT NULL` | 下单时收货人快照 |
| `receiver_phone` | `VARCHAR(30)` | `NOT NULL` | 收货电话快照 |
| `full_address` | `VARCHAR(500)` | `NOT NULL` | 完整地址快照 |
| `carrier` | `VARCHAR(100)` | 可空 | 承运商 |
| `tracking_number` | `VARCHAR(100)` | 可空 | 物流单号 |
| `status` | `VARCHAR(20)` | `PREPARED/SHIPPED/DELIVERED/CANCELLED` | 发货状态 |
| `shipped_at` | `DATETIME(6)` | 可空 | 实际发出时间 |
| `delivered_at` | `DATETIME(6)` | 可空 | 实际送达时间 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |
| `updated_at` | `DATETIME(6)` | `NOT NULL` | 修改时间 |

### 9.2 `shipment_item`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `shipment_item_id` | `BIGINT UNSIGNED` | PK | 发货明细 ID |
| `shipment_id` | `BIGINT UNSIGNED` | FK → `shipment` | 发货单 |
| `order_item_id` | `BIGINT UNSIGNED` | FK → `sales_order_item` | 订单明细 |
| `quantity` | `INT UNSIGNED` | `> 0` | 本批数量 |
| `created_at` | `DATETIME(6)` | `NOT NULL` | 创建时间 |

`(shipment_id, order_item_id)` 唯一。累计发货数量由事务校验，不能超过订单数量。

### 9.3 `inventory_movement`

| 字段 | 类型 | 主键/外键/约束 | 说明 |
|---|---|---|---|
| `movement_id` | `BIGINT UNSIGNED` | PK | 库存流水 ID |
| `book_id` | `BIGINT UNSIGNED` | 复合 FK 组成 | 图书 |
| `location_id` | `BIGINT UNSIGNED` | 复合 FK 组成 | 库存地点 |
| `movement_type` | `VARCHAR(20)` | `PURCHASE_IN/SALE_OUT/RETURN_IN/ADJUSTMENT` | 流水类型 |
| `quantity_change` | `INT` | `NOT NULL`；不能为 0 | 带符号数量变化 |
| `reference_type` | `VARCHAR(30)` | 可空 | 关联业务类型 |
| `reference_id` | `BIGINT UNSIGNED` | 可空 | 关联业务主键 |
| `operator_staff_id` | `BIGINT UNSIGNED` | FK → `staff_user`；可空 | 操作员工 |
| `note` | `VARCHAR(500)` | 可空 | 备注 |
| `occurred_at` | `DATETIME(6)` | `NOT NULL` | 发生时间 |

## 10. 视图

| 视图 | 用途 |
|---|---|
| `v_book_catalog` | 聚合作者、关键词、出版社、丛书和总可用库存 |
| `v_inventory_availability` | 汇总每本书的在库量、预留量和可用量 |
| `v_customer_order_summary` | 汇总顾客订单金额、付款和发货状态 |

## 11. 索引说明

除主键、外键自动所需索引和唯一索引外，主要检索索引包括：

| 表 | 索引 | 目的 |
|---|---|---|
| `book` | `(title)` | 书名模糊查询的词头匹配和排序 |
| `book` | `(publisher_id)` | 按出版社查询 |
| `customer` | `(status, credit_level)` | 客户筛选 |
| `customer_address` | `(customer_id, is_default)` | 顾客地址列表 |
| `shortage_request` | `(book_id, status, registered_at)` | 待处理缺书 |
| `purchase_order` | `(supplier_id, status, ordered_at)` | 供应商采购查询 |
| `sales_order` | `(customer_id, ordered_at)` | 顾客历史订单 |
| `sales_order` | `(status, payment_status)` | 待处理订单 |
| `inventory_reservation` | `(status, book_id, location_id)` | 查询有效预留 |
| `payment` | `(order_id, status, paid_at)` | 订单付款记录 |
| `account_transaction` | `(customer_id, occurred_at)` | 顾客账户流水 |
| `inventory_movement` | `(book_id, occurred_at)` | 库存审计 |
| `shipment` | `(order_id, status, shipped_at)` | 订单物流记录 |

## 12. 设计取舍

1. 不把库存量放在 `book` 表，而在 `inventory` 中按地点保存，支持多仓和最低库存。
2. 作者和关键词使用有序关联表，并同时使用主键顺序和触发器限制数量。
3. 订单保存价格、折扣和地址快照，历史记录不随主数据修改而变化。
4. 预留量与在库量分开，允许“有货先预留、缺货后补货”。
5. 付款使用幂等键，账户和库存使用流水表保留审计证据。
6. 第一版不设置数据库级用户角色脚本，正式授权脚本不会包含真实口令，并将作为后续独立交付物。
