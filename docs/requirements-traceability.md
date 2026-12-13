# 需求追踪矩阵

文档版本：0.2
维护人：B（应用与验收负责人）
日期：2026-12-12
依据：`docs/requirements.md` v0.1（含 BR-10a 修订）、实际 DDL/Java 代码、A 的验证记录、B 的独立验证记录
说明：每个 P0 需求追踪到数据库对象、接口和测试用例。代码侧实际命名与文档不一致处已在备注标明。

## 1. 功能需求追踪

| 需求编号 | 功能 | 优先级 | 数据库对象 | 接口/实现 | 测试用例 | 覆盖 |
|---|---|---|---|---|---|---|
| REQ-AUTH-001 | 顾客注册登录资料 | P0 | customer, app_session | POST /api/auth/register, /customer/login, GET/POST /api/customer/profile | B-TC-04、B-TC-18；A 验证记录"顾客登录" | ✅ |
| REQ-AUTH-002 | 员工登录会话授权 | P0 | staff_user, staff_role, app_session | POST /api/auth/staff/login, GET /api/auth/me | B-TC-05, B-TC-09；A"角色授权/CSRF" | ✅ |
| REQ-CAT-001 | 图书目录维护查询 | P0 | book, publisher | GET /api/books, v_book_catalog | B-TC-02/03 | ✅ |
| REQ-CAT-002 | 多作者及顺序 | P0 | book_author, trg_book_author_max_four | Java 批量插入 | A"作者数量上限" | ✅ |
| REQ-CAT-003 | 关键词及顺序 | P0 | book_keyword, trg_book_keyword_max_ten | Java 批量插入 | A"关键词数量上限" | ✅ |
| REQ-CAT-004 | 出版社丛书管理 | P0 | publisher, book_series | GET /api/admin/series；POST /api/admin/books 支持 seriesName 自动建丛书 | B-TC-19；A 数据字典 | ✅ |
| REQ-INV-001 | 多地点库存预警 | P0 | inventory, inventory_location, v_inventory_availability | GET /api/admin/inventory | 高级验证 v_inventory_availability | ✅ |
| REQ-SUP-001 | 供应商供书关系 | P0 | supplier, book_supplier | GET/POST /api/admin/supplier-books；新书支持 supplierId/supplierBookCode/purchasePrice/leadTimeDays | B-TC-19 | ✅ |
| REQ-SHO-001 | 手工缺书登记 | P0 | shortage_request | GET/POST /api/admin/shortages；目录外允许 book_id 为空并填 ISBN/书名/出版社 | B-TC-20；A"缺书记录" | ✅ |
| REQ-SHO-002 | 顾客缺书/库存不足请求 | P1 | shortage_request + Java createOrder | createOrder 写缺书；POST /api/customer/shortages 支持目录外询价，重复开放询价返回 409 | B-TC-21；A"缺书预订1本" | ✅ |
| REQ-PUR-001 | 缺书生成采购单 | P0 | purchase_order, purchase_order_item | POST /api/admin/purchase-orders | A 高级验证"生成采购单" | ✅ |
| REQ-PUR-002 | 采购到货入库 | P0 | purchase_receipt, inventory, inventory_movement | POST /admin/purchase-orders/{no}/receive | A"到货入库幂等" | ✅ |
| REQ-PUR-003 | 重复到货幂等+缺货优先 | P0 | sp_receive_purchase_order_item, sp_allocate_backorders_for_book | 同上 | A"重复到货幂等/优先分配" | ✅ |
| REQ-CUS-001 | 客户资料地址 | P0 | customer, customer_address | GET/POST /api/customer/addresses、/default、/delete；软删除 is_active | B-TC-18、B-TC-22 | ✅ |
| REQ-CUS-002 | 五级信用折扣额度 | P0 | credit_policy, customer | GET /api/admin/credit-policies；POST /api/admin/customers/{id}/credit | B-TC-04/06、B-TC-23 | ✅ |
| REQ-ORD-001 | 多图书订单 | P0 | sales_order, sales_order_item | POST /api/orders | B-TC-06 | ✅ |
| REQ-ORD-002 | 缺货预订 | P0 | sales_order_item, shortage_request | createOrder | A"缺书预订1本" | ✅ |
| REQ-ORD-003 | 库存预留 | P0 | inventory_reservation, inventory | createOrder + 行锁 | A"并发预留/超卖防护" | ✅ |
| REQ-ORD-004 | 取消订单退款 | P0 | sp_cancel_sales_order, refund | POST /api/orders/{no}/cancel | A"重复取消幂等/退款" | ✅ |
| REQ-PAY-001 | 账户余额付款 | P0 | payment, sp_record_payment, account_transaction | POST /api/orders/{no}/pay；POST /api/admin/customers/{id}/balance 后台收款 | B-TC-07/08、B-TC-24；A"付款幂等" | ✅ |
| REQ-PAY-002 | 发货前付款信用校验 | P0 | OrderService.shipOrderOnce | POST /api/orders/{no}/ship | B-TC-09/10；A"未付款不能发货" | ✅ |
| REQ-SHIP-001 | 分批发货 | P1 | shipment, shipment_item | POST /api/orders/{no}/ship | A"分批发货/累计数量" | ✅ |
| REQ-QRY-001 | 网上浏览组合查询 | P0 | v_book_catalog | GET /api/books?q= | B-TC-02/03 | ✅ |
| REQ-QRY-002 | 顾客订单物流查询 | P0 | v_customer_order_summary | GET /api/customer/orders | A"跨顾客订单阻止" | ✅ |
| REQ-SEC-001 | 最小权限安全访问 | P0 | bookstore_app 账户, app_session | 参数化SQL + CSRF + PBKDF2 | A"最小权限/CSRF/越权"；B-TC-09 | ✅ |
| REQ-NFR-001 | 数据一致性 | P0 | 显式事务 + 行锁 | createOrder/pay/ship/cancel | B-TC-06/07/10；A 事务验证 | ✅ |
| REQ-NFR-002 | 性能恢复证据 | P0 | 索引 + 逻辑备份 | 备份恢复脚本 | 高级验证第5-8节；B 备份复现 | ✅ |

## 2. 补充验收（2026-12-12）

本轮把实验 15/16/17 指导书中的管理端缺口补齐，并把 Windows `127.0.0.1:8091` 切换到新版代码；数据仍为同一 WSL2 MySQL 9.3.0 实例。

| 补充项 | 数据库/实现 | 验证结果 |
|---|---|---|
| 顾客资料编辑 | `POST /api/customer/profile` → `OrderService.updateCustomerProfile` | 资料更新后重新登录可见 |
| 地址增改、默认、软删除 | `customer_address.is_active`；`saveAddress`/`setDefaultAddress`/`deleteAddress` | 新增、修改、设默认、删除均成功，列表不再返回已删除地址 |
| 后台收款 | `rechargeCustomer` 写 `account_transaction` | 充值 0.01 成功，余额与流水一致，测试后恢复 |
| 信用调级与策略查询 | `updateCustomerCredit`、`creditPolicies` | 同级调整成功，策略返回 5 条 |
| 目录外手工缺书 | `shortage_request.book_id` 可空 + ISBN/书名/出版社 | 后台登记成功，列表返回目录外字段 |
| 顾客目录外询价 | `POST /api/customer/shortages` | 首次成功，重复开放询价返回 409 |
| 供应商供书目录 | `supplierBooks`/`saveSupplierBook` | 保存后查询可见 |
| 丛书与新书供应商 | `createBook` 自动 `ensureSeries` + 写 `book_supplier` | 新书带丛书/供应商创建成功，测试数据已清理 |

## 3. 覆盖结论

- 27 项功能需求（含 P1 共 27 项）全部追踪到数据库对象、接口和至少一个测试用例，无孤儿需求。
- P0 需求 24 项，覆盖率 100%。

## 4. 追踪核对中发现并修复的文档问题

| 编号 | 问题 | 处理 |
|---|---|---|
| F-01 | REQ-PAY-001 原措辞"付款成功后更新余额、订单已付额和流水"，但 ONLINE 支付实际不进余额/不写账户流水 | 已修订 REQ-PAY-001 验收标准并新增 BR-10a，区分账户支付与外部支付 |
| F-02 | requirements.md 追踪规则示例把下单写成 `sp_create_sales_order`，但 DB 无此过程（实际由 Java `OrderService` 事务实现）；验收出口措辞同样误导 | 已修订第 140 行示例与第 154 行验收出口，标明实际实现命名 |

## 5. 备注

- `transaction-design.md` 中的 `sp_create_sales_order`/`sp_create_shipment`/`sp_receive_purchase_order` 均为"入口建议"措辞的设计阶段命名，非最终实现；已在 requirements.md 明确说明，避免答辩时被误认为实现缺失。
