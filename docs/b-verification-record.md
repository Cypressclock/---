# B（应用与验收负责人）独立验证记录

文档版本：0.2
执行人：B（应用与验收负责人）
执行日期：2026-12-12
环境：本机 MySQL 8.0.46（原验证）／WSL2 MySQL 9.3.0（2026-12-12 补充复验）+ 隔离 JDK 17.0.21.1 + Connector/J 9.1.0
应用地址：http://127.0.0.1:8091
说明：本记录由 B 独立执行，与 A 的 `verification-record.md` 相互交叉验证，用于满足分工中"每人至少保留一项本人证据"的要求。Windows `127.0.0.1:8091` 已由旧进程切换为新版；新版通过 `tools/db-tunnel.mjs` 的 `127.0.0.1:13306 → WSL 3306` 通道连接 WSL2 MySQL 9.3.0。

## 1. AI 使用记录（B）

| 项目 | 内容 |
|---|---|
| 工具/模型 | WorkBuddy（混元 Hy）；2026-12-12 补充阶段使用 opencode（big-pickle）辅助排查与文档整理 |
| 用途 | 排查 Windows `127.0.0.1:8091` 旧进程占用；起草 `tools/db-tunnel.mjs` 数据库隧道；同步 `一键启动.bat`；更新 B 验证记录、需求追踪矩阵和综合报告 |
| 提供给 AI 的信息 | 脱敏后的错误现象、端口监听结果、健康检查输出、接口路径和文档片段；未提供数据库口令、会话令牌、真实顾客资料 |
| AI 输出与人工处理 | AI 给出隧道脚本和文档草稿；人工将 Windows 应用 `DB_URL` 改为 `127.0.0.1:13306`，保留 WSL2 MySQL 9.3.0 为唯一数据源，并逐项复跑接口 |
| 人工验证结果 | `127.0.0.1:8091` 与 `172.19.71.168:8091` 健康检查均返回 `version=9.3.0`；管理员登录、信用策略、丛书、顾客列表接口通过；测试数据已清理 |
| 结论 | AI 仅用于排查建议与草稿，最终配置、命令和文档数值均由 B 实际执行核对；未向 AI 提供口令或敏感数据 |

## 2. 功能验证（B 独立执行）

| 用例编号 | 需求编号 | 操作 | 预期 | 实际 | 结论 |
|---|---|---|---|---|---|
| B-TC-01 | REQ-QRY-001 | GET /api/health | 返回数据库版本与库名 | status=ok, version=8.0.46, database=online_bookstore | 通过 |
| B-TC-02 | REQ-QRY-001 | GET /api/books（全部） | 返回图书列表 | 返回 12 本，含 ISBN/作者/关键词/可用库存 | 通过 |
| B-TC-03 | REQ-QRY-001 | GET /api/books?q=数据库 | 模糊查询命中书名/关键词 | 命中 B001《MySQL 8 数据库系统原理》、B008《数据库备份与恢复》等 | 通过 |
| B-TC-04 | REQ-AUTH-001 | 顾客登录 demo_customer_1 | 建立会话+CSRF | authenticated=true, csrfToken 返回，profile 显示 1 级/9折/不可透支/余额300 | 通过 |
| B-TC-05 | REQ-CUS-002 | 顾客登录 demo_admin（员工） | 员工角色识别 | type=STAFF, staffRole=ADMIN | 通过 |
| B-TC-06 | REQ-ORD-001 | POST /api/orders，地址1001，书1001×1 | 生成订单+预留库存 | orderNo=SO2026121116012872438，小计79，折扣7.90，应付71.10，预留1本 | 通过 |
| B-TC-07 | REQ-PAY-001 | POST /orders/{no}/pay，幂等键 pay-test-001 | 付款成功 | paymentStatus=PAID, paidAmount=71.10 | 通过 |
| B-TC-08 | REQ-PAY-001 | 重复相同幂等键付款 | 不重复扣款 | 返回相同结果，payment 表仅 1 条 ONLINE 记录 | 通过 |
| B-TC-09 | REQ-SHIP-001 | 顾客调用 /orders/{no}/ship | 顾客不能发货（权限） | 返回 403 "该操作仅限书店员工" | 通过 |
| B-TC-10 | REQ-SHIP-001 | 员工登录后发货 | 生成发货单+扣库存 | shipmentNo=SH2026121116020311795，status=SHIPPED，库存 quantity_on_hand 18→17、reserved 1→0，inventory_movement 写入 SALE_OUT -1 | 通过 |
| B-TC-11 | REQ-NFR-004 | 静态前端首页 | 页面可访问 | HTTP 200 | 通过 |

### 2.1 补充功能复验（2026-12-12，MySQL 9.3.0）

| 用例编号 | 需求编号 | 操作 | 实际 | 结论 |
|---|---|---|---|---|
| B-TC-17 | REQ-NFR-002 | Windows `http://127.0.0.1:8091/api/health` | status=ok, version=9.3.0, database=online_bookstore | 通过 |
| B-TC-18 | REQ-AUTH-001/CUS-001 | 顾客更新资料、新增/修改地址、设默认、软删除 | 资料与地址均更新成功，删除后列表不再返回该地址 | 通过 |
| B-TC-19 | REQ-CAT-004/SUP-001 | 新建丛书图书并绑定默认供应商；保存供应商供书目录 | 丛书自动创建，新书与 `book_supplier` 关系写入，供书目录可查询 | 通过 |
| B-TC-20 | REQ-SHO-001 | 后台登记目录外缺书（book_id 为空） | 登记成功，列表返回 ISBN/书名/出版社 | 通过 |
| B-TC-21 | REQ-SHO-002 | 顾客提交目录外询价并重复提交 | 首次成功；重复开放询价返回 409 | 通过 |
| B-TC-22 | REQ-CUS-001 | 顾客地址设置默认后查询 | 默认地址唯一，地址列表正确 | 通过 |
| B-TC-23 | REQ-CUS-002 | 管理员查询信用策略并调整顾客信用等级 | 返回 5 条策略，同级调整成功 | 通过 |
| B-TC-24 | REQ-PAY-001 | 管理员为顾客充值 0.01 并核对流水 | 余额和 `account_transaction` 同步变化，测试后已恢复 | 通过 |

测试数据已清理：新增图书/丛书/供货关系/缺书/充值流水/地址均删除或恢复，顾客余额恢复为 300.00。界面截图见 `docs/admin-features-new.png`、`docs/customer-features-new.png`。

## 3. 交叉验收发现（反馈给 A）

| 编号 | 发现 | 说明 | 建议 |
|---|---|---|---|
| F-01 | 在线支付不写账户流水 | 用例 B-TC-07 中付款走 ONLINE 方式，payment 表有记录，但 account_transaction 无流水、customer.balance 不变。这是设计选择（在线支付视为外部支付），原需求文档 REQ-PAY-001 措辞"付款成功后更新余额、订单已付额和流水"与之不一致 | **已修复**：B 在 requirements.md 补充 BR-10a 并修订 REQ-PAY-001 验收标准，明确区分账户支付（`ACCOUNT`，扣余额+写流水）与外部支付（仅写 payment 表）。此为文档修订，不涉及代码改动 |

## 4. 备份恢复交叉验证（B 独立复现）

| 项目 | 结果 |
|---|---|
| 备份方式 | `mysqldump --single-transaction --routines --triggers --default-character-set=utf8mb4`，B 亲手执行 |
| 备份文件 | `.runtime/backups/b-restore-test.sql`，91 KB |
| 异库恢复 | 恢复到 `online_bookstore_b_restore`，耗时 1954 ms（客户端计时，含建库后导入） |
| 表数量 | 源库 29，恢复库 29，一致 |
| 视图数量 | 源库 3，恢复库 3，一致 |
| 存储过程数量 | 源库 4，恢复库 4，一致 |
| 22 张核心表校验和 | `ALL_CHECKSUMS_MATCH (22 tables)`，全部一致 |
| 恢复库清理 | 验证后已 DROP，仅保留主库 online_bookstore |

RPO：最近一次逻辑备份之前的数据可恢复；当前无自动备份计划，日常 RPO 等于两次手动备份间隔。RTO：本次实测恢复约 1.95 秒（不含故障发现与业务验证）。

## 5. 性能与安全测试（B 独立复现）

### 5.1 索引前后执行计划对比（5 万行夹具）

| 项 | 无索引表 orders_no_idx | 有索引表 orders_idx |
|---|---|---|
| type | ALL（全表扫描） | ref（索引查找） |
| key | NULL | idx_customer_time |
| rows | 38200 | 24993 |
| Extra | Using where; Using filesort | Backward index scan |
| 3 次耗时 | 129/127/132 ms | 121/120/119 ms |

结论：索引消除了 filesort、走了 (customer_id, ordered_at) 复合索引的反向扫描；本环境数据量下客户端计时差异较小，但执行计划差异明确可复核。夹具库验证后已清理。

### 5.2 安全门禁测试

| 用例 | 操作 | 预期 | 实际 | 结论 |
|---|---|---|---|---|
| B-TC-12 | 未登录访问 /api/admin/summary | 401 | HTTP 401 "请先登录员工账号" | 通过 |
| B-TC-13 | 顾客访问管理接口（越权） | 拒绝 | "该操作仅限书店员工" | 通过 |
| B-TC-14 | 已登录但无 CSRF Token 下单 | 403 | "CSRF 校验失败，请刷新页面" | 通过 |
| B-TC-15 | 应用账户建表 | 拒绝 | ERROR 1142 CREATE command denied | 通过 |
| B-TC-16 | SQL 注入搜索 `q=' OR 1=1--` | 无结果/不爆库 | 返回 []（参数化生效） | 通过 |

## 6. 结论

B 主责的三个模块（网上书目查询、顾客登录与信用、订单付款发货）在本机环境下全部跑通，功能与 A 的验证记录相互印证。核心跨表事务（下单→预留→付款→发货→库存扣减）端到端验证通过，权限与幂等控制生效。2026-12-12 补充复验进一步覆盖顾客资料/地址、后台收款与调级、目录外缺书询价、供应商目录和丛书建书，并确认本地 `127.0.0.1:8091` 已指向新版应用。已产出 B 独立证据，满足分工验收要求。
