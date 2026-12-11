# 网上书店核心事务设计

文档版本：0.1（本地草稿）  
适用数据库：MySQL 8.4 LTS / InnoDB  
相关需求：REQ-ORD-001 至 REQ-ORD-003、REQ-PAY-001、REQ-PAY-002、REQ-SHIP-001、REQ-PUR-002、REQ-NFR-001

## 1. 目标

本设计保证以下关键业务在并发、异常和重复请求下仍保持一致：

1. 顾客创建多图书订单并预留可用库存。
2. 缺货部分进入待补货状态，不产生负库存。
3. 两个顾客并发购买最后一件库存时只有一个请求成功预留。
4. 付款请求重复提交时不重复扣款。
5. 非信用客户未付款不得发货；信用客户只能在额度内透支。
6. 同一订单可多次发货，累计发货量不超过订购量。
7. 采购到货增加库存并写入库存流水。
8. 任一步骤失败时，订单、库存、预留、付款和流水一起回滚。

## 2. 事务原则

### 2.1 隔离级别

应用连接使用 `READ COMMITTED`：

```sql
SET SESSION TRANSACTION ISOLATION LEVEL READ COMMITTED;
```

理由：

- 业务只通过显式 `SELECT ... FOR UPDATE` 锁定需要修改的行。
- 降低可重复读下范围锁和间隙锁造成额外死锁的概率。
- 每次查询读取最新已提交状态，适合库存和订单状态检查。

所有库存与金额变更必须在同一数据库事务内完成，不能依赖页面重新查询后“再保存”。

### 2.2 锁顺序

所有涉及多个对象的写事务按以下顺序申请锁：

1. `customer`
2. `sales_order`
3. `sales_order_item`
4. `inventory` 与 `inventory_reservation`
5. `payment`、`account_transaction`
6. `shipment`、`shipment_item`
7. `inventory_movement`

同一批库存按 `(book_id, location_id)` 升序锁定，避免两个订单以相反顺序锁库存行。

采购入库只涉及：

1. `purchase_order_item`
2. `inventory`
3. `inventory_movement`
4. `shortage_request`

### 2.3 幂等

- 创建订单使用唯一业务订单号防止重复下单。
- 付款使用唯一的 `payment.idempotency_key`。
- 账户流水使用唯一的 `account_transaction.reference_no`。
- 同一幂等键再次提交时，返回第一次成功结果，不再次修改余额或订单。

## 3. 金额与信用规则

### 3.1 订单金额

```text
line_amount      = quantity × unit_price × discount_rate
subtotal_amount  = Σ(quantity × unit_price)
discount_amount  = subtotal_amount - Σ(line_amount)
payable_amount   = subtotal_amount - discount_amount
```

金额先由数据库精确保存，写库前统一四舍五入到两位小数。最终订单必须满足：

```text
payable_amount = subtotal_amount - discount_amount
```

订单创建时把当前 `discount_rate`、图书 `price` 和收货信息写入快照。后续修改信用策略或图书价格不影响历史订单。

### 3.2 账户余额和信用额度

`customer.balance` 是当前账户余额：

- 正数：预付余额。
- 零：无预付余额。
- 负数：已使用的信用额度。

信用策略：

- `allow_credit = FALSE` 或 `credit_limit = 0` 时，账户余额不得小于零。
- `allow_credit = TRUE` 且 `credit_limit` 为有限数时，`balance >= -credit_limit`。
- `allow_credit = TRUE` 且 `credit_limit IS NULL` 时，不限制透支金额。

发货时如果订单仍有未付金额：

1. 锁定顾客和订单。
2. 计算 `unpaid_amount = payable_amount - paid_amount`。
3. 若客户信用规则允许，将 `unpaid_amount` 从账户余额扣除，允许余额进入信用额度。
4. 生成 `payment.method = 'ACCOUNT'` 的成功付款记录。
5. 生成 `account_transaction.txn_type = 'PAYMENT'` 的账户流水。
6. 将订单 `paid_amount` 更新至 `payable_amount`。

若不允许使用信用，则必须在发货前通过外部方式或已有预付余额完成付款。

## 4. 创建订单事务

入口建议：`sp_create_sales_order` 存储过程，或服务层中的单个 JDBC 事务。

输入：

- 顾客 ID。
- 顾客自己的地址 ID。
- 订单号。
- 图书及数量列表，每项为 `(book_id, quantity)`。
- 可选客户端请求号，映射到唯一订单号。

### 4.1 步骤

```text
BEGIN
1. 锁定并读取有效顾客：
   SELECT ... FROM customer WHERE customer_id = ? FOR UPDATE;
2. 读取信用策略，确认顾客状态为 ACTIVE。
3. 锁定订单地址，并校验 address.customer_id = 当前顾客。
4. 按 book_id 升序读取图书目录、价格、销售状态。
5. 按 (book_id, location_id) 升序执行：
   SELECT ... FROM inventory
   WHERE book_id IN (...)
   ORDER BY book_id, location_id
   FOR UPDATE;
6. 为每个订单项计算折扣、行金额和订单汇总。
7. 插入 sales_order，状态为 CREATED。
8. 对每本书依次分配可用量：
   reserve_qty = MIN(remaining_order_qty,
                     inventory.quantity_on_hand
                     - inventory.quantity_reserved);
9. 插入 sales_order_item，保存价格快照和 reserved_quantity。
10. 插入 inventory_reservation，状态为 ACTIVE。
11. 更新 inventory.quantity_reserved。
12. 未满足数量形成 shortage_request(source='BACKORDER') 或
    与现有开放缺书记录按业务规则合并。
13. 将订单状态改为 CONFIRMED。
COMMIT
```

### 4.2 一致性约束

每次增加预留量必须同时满足：

```text
inventory.quantity_reserved + reserve_qty <= inventory.quantity_on_hand
```

这张库存行已在事务内锁定，因此并发订单会顺序检查，不会同时看到同一份可用库存。

订单明细必须满足：

```text
reserved_quantity + shipped_quantity <= quantity
```

### 4.3 失败处理

以下任一情况均抛出业务异常并回滚：

- 顾客不存在、已冻结或已关闭。
- 收货地址不属于当前顾客。
- 图书不存在、已停售或列表为空。
- 订单数量不是正整数。
- 订单总额计算不一致。
- 数据库约束冲突。

库存不足本身不是订单失败条件；只有实际可用的数量会被预留，差额进入缺货预订。

## 5. 付款事务

入口建议：`sp_record_payment`。

### 5.1 步骤

```text
BEGIN
1. 按 order_no 找到订单，仅获取 customer_id。
2. 锁定 customer 行。
3. 锁定 sales_order 行。
4. 校验订单未取消且 amount <= payable_amount - paid_amount。
5. 尝试插入幂等键对应的 payment，状态 PENDING。
   若唯一键冲突，读取原记录并返回原结果。
6. 若 method = 'ACCOUNT'：
   a. 锁定并读取最新 customer.balance；
   b. 按信用策略检查扣款后余额；
   c. 更新 customer.balance；
   d. 插入 account_transaction(PAYMENT，金额为负)。
7. 将 payment 状态改为 SUCCEEDED，记录 paid_at。
8. 累加 sales_order.paid_amount。
9. 根据累计已付金额更新 payment_status。
COMMIT
```

外部支付方式成功时只更新 `payment` 和订单已付额，不直接修改账户余额；如果需要把外部来款存入账户，应另走充值事务。

### 5.2 重复请求

同一 `idempotency_key`：

- 第一次成功：返回新付款 ID。
- 后续请求：返回同一付款结果，不再次修改订单和余额。
- 第一次失败：允许按明确规则重试，不能盲目复用失败记录。

## 6. 发货事务

入口建议：`sp_create_shipment`。

### 6.1 前置条件

- 订单未取消，也未全部发完。
- 本次明细数量为正，且不超过订单剩余待发数量。
- 本次发货只能使用已预留库存。
- 地址信息在事务中写入 `shipment` 快照。

### 6.2 步骤

```text
BEGIN
1. 锁定 customer。
2. 锁定 sales_order。
3. 锁定相关 sales_order_item。
4. 按顺序锁定相关 inventory_reservation 和 inventory。
5. 校验付款条件：
   - 已付足：无需信用操作；
   - 未付足且信用允许：按“账户余额和信用额度”规则扣款；
   - 不符合：拒绝发货。
6. 插入 shipment，保存收货人、电话、完整地址快照。
7. 对每个发货明细：
   a. 插入 shipment_item；
   b. 增加 order_item.shipped_quantity；
   c. 减少 order_item.reserved_quantity；
   d. 减少 inventory.quantity_on_hand；
   e. 减少 inventory.quantity_reserved；
   f. 写入 inventory_movement(SALE_OUT, -quantity)；
   g. 消耗或部分消耗 inventory_reservation。
8. 根据所有明细累计状态更新订单：
   - 有发货且仍有未发：PARTIALLY_SHIPPED；
   - 全部发完：SHIPPED。
9. 若全部发货且所有发货单已送达：COMPLETED。
COMMIT
```

### 6.3 防止超发

`shipment_item.quantity` 的累计和不能超过 `sales_order_item.quantity - shipped_quantity`。检查必须在锁定 `sales_order_item` 后执行。

## 7. 取消和释放预留

仅允许取消尚未发货或尚无发货明细的订单。

```text
BEGIN
1. 按锁顺序锁定 customer、sales_order、order_item。
2. 锁定相关 inventory 和 ACTIVE reservation。
3. 对每条有效预留：
   inventory.quantity_reserved -= reservation.quantity；
   reservation.status = RELEASED；
   order_item.reserved_quantity = 0。
4. 如有已付款项：
   a. 外部付款：创建退款记录；
   b. 账户付款：增加 customer.balance 并写账户流水；
   c. 订单付款状态改为 REFUNDED。
5. 订单状态改为 CANCELLED。
COMMIT
```

已经发货的订单不能直接取消，应先执行退货入库流程。

## 8. 采购到货入库

入口建议：`sp_receive_purchase_order`。

```text
BEGIN
1. 锁定 purchase_order 和相关 purchase_order_item。
2. 校验本次到货量不超过 quantity - received_quantity。
3. 按 (book_id, location_id) 升序锁定 inventory。
4. 若库存行不存在，先创建零库存行，再锁定读取。
5. 增加 inventory.quantity_on_hand。
6. 增加 purchase_order_item.received_quantity。
7. 写入 inventory_movement(PURCHASE_IN, +quantity)。
8. 将对应缺书请求从 OPEN 更新为 FULFILLED 或保留差额。
9. 按等待顺序为缺货订单补做预留；仍不足部分保持待补货。
10. 更新采购单为 PARTIALLY_RECEIVED 或 RECEIVED。
COMMIT
```

“先创建零库存行再锁定”必须使用可控的唯一键冲突处理，不能通过先查后插的无锁逻辑判断。

## 9. 并发场景与预期

| 场景 | 两个会话的操作 | 预期结果 |
|---|---|---|
| 最后一件库存 | 两个顾客同时购买同一本书各 1 本 | 一个成功预留，另一个按缺货预订处理或提示 |
| 重复付款 | 同一幂等键提交两次 | 只生成一条成功付款，只扣一次款 |
| 信用超额 | 两名顾客订单同时发货且共用同一账户 | 顾客行锁逐个校验，第二笔不能突破额度 |
| 分批发货 | 先发 2 本，再发剩余 1 本 | 累计发货量等于 3，未超发 |
| 取消订单 | 页面重复点击取消 | 只释放一次预留，只退款一次 |
| 采购入库 | 同一采购明细重复确认到货 | 第二次不能再次增加库存 |
| 死锁 | 两个事务竞争多本书库存 | 数据库选择一个事务回滚，应用有限次重试 |

## 10. JDBC 事务边界

```java
Connection conn = dataSource.getConnection();
try {
    conn.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
    conn.setAutoCommit(false);

    // 1. 锁定顾客
    // 2. 锁定订单和明细
    // 3. 按 book_id、location_id 排序锁定库存
    // 4. 参数化写入业务数据

    conn.commit();
} catch (SQLException ex) {
    conn.rollback();
    throw ex;
} finally {
    conn.setAutoCommit(true);
    conn.close();
}
```

要求：

- 使用 `PreparedStatement`，禁止拼接用户输入。
- `ResultSet`、`PreparedStatement`、`Connection` 使用 try-with-resources 或统一关闭。
- 业务校验异常和数据库异常都必须回滚。
- 不得在事务提交前调用远程邮件或外部物流接口；应先提交数据库，再通过可靠消息或补偿处理外部动作。

## 11. 死锁与异常处理

| MySQL 错误 | 含义 | 应用策略 |
|---|---|---|
| SQLSTATE `40001` / 错误 1213 | 死锁，事务被回滚 | 整个事务最多自动重试 3 次 |
| 错误 1205 | 锁等待超时 | 提示稍后重试，可进行一次重试 |
| SQLSTATE `45000` | 业务规则由触发器或过程拒绝 | 返回明确业务错误，不自动重试 |
| 唯一键冲突 | 可能为重复订单、重复付款或重复预留 | 查询幂等键并返回已存在结果 |

重试必须从 `BEGIN` 开始重新执行整个事务，不能只重试失败的单条 SQL。

## 12. 测试用例

| 用例编号 | 需求编号 | 测试内容 | 预期结果 |
|---|---|---|---|
| TC-ORD-001 | REQ-ORD-001 | 一个订单包含三本书 | 三条明细、金额和汇总一致 |
| TC-ORD-002 | REQ-ORD-002 | 订购 5 本，可用 2 本 | 预留 2 本，缺书 3 本，订单仍可确认 |
| TC-ORD-003 | REQ-ORD-003 | 两会话并发购买最后 1 本 | 成功预留总量不超过 1 |
| TC-PAY-001 | REQ-PAY-001 | 同一幂等键付款两次 | 仅一条成功付款，余额只变一次 |
| TC-PAY-002 | REQ-CUS-002 | 信用 3 级客户支付后余额低于 -500 | 事务拒绝，余额和订单均回滚 |
| TC-SHIP-001 | REQ-PAY-002 | 1 级客户未付款申请发货 | 拒绝发货，预留和库存不改变 |
| TC-SHIP-002 | REQ-SHIP-001 | 订单三本书分两批发货 | 两批发货累计数量正确 |
| TC-CAN-001 | REQ-ORD-003 | 取消已有预留和付款的订单 | 只释放一次库存并只退款一次 |
| TC-PUR-001 | REQ-PUR-002 | 到货 10 本后重复提交同一到货 | 库存只增加一次 |
| TC-DEAD-001 | REQ-NFR-001 | 两会话反向购买多本书 | 发生死锁时有回滚和重试记录 |
| TC-AUTH-001 | REQ-CUS-001 | 使用其他顾客的地址下单 | 拒绝并回滚订单 |

每个用例必须保存 SQL、会话顺序、提交/回滚结果和截图或日志证据。

## 13. 实现状态

已实现：

1. Java `OrderService.createOrder`：创建订单并预留库存。
2. `sp_record_payment`：记录付款和账户流水。
3. Java `OrderService.shipOrder`：当前预留库存发货和出库流水。
4. `sp_cancel_sales_order`：释放预留并幂等退款。
5. `sp_receive_purchase_order_item`：幂等到货入库。
6. `sp_allocate_backorders_for_book`：缺货订单优先补预留。

业务异常统一通过 SQLSTATE `45000` 或 HTTP 400/403/409 返回。已验证项目见 `advanced-verification.md`。
