# 网上书店管理系统实现说明

文档版本：0.2  
实现日期：2026-12-11  
运行环境：JDK 17、MySQL 8.0.37、MySQL Connector/J 9.1.0

## 1. 当前实现范围

本批已实现一个可运行的数据库课程设计原型：

- MySQL 数据库、演示数据和两个存储过程。
- JDK 17 原生 HTTP 服务。
- JDBC 参数化数据库访问。
- 图书组合查询和库存可用量展示。
- 顾客多图书下单、五级信用折扣和库存预留。
- 实时库存限制、库存不足整单拒绝和库存自动刷新。
- 员工主动补货与缺书驱动采购。
- 账户余额付款和付款幂等控制。
- 订单查询、订单发货和分批发货数据结构。
- 书店管理看板、库存预警、开放缺书和订单处理。
- 顾客端与书店端响应式前端原型。

## 2. 架构

```text
浏览器
  │ HTML / CSS / JavaScript
  ▼
JDK 阻塞式 HTTP 服务
  │ JSON API
  ▼
OrderService
  │ JDBC PreparedStatement + 显式事务 + 行锁
  ▼
MySQL 8
  ├─ 31 张 InnoDB 业务表
  ├─ 3 个聚合视图
  ├─ 2 个数量限制触发器
  └─ 4 个存储过程
```

HTTP 层使用阻塞式 `ServerSocket`，原因是当前 Windows 运行环境限制了 Java NIO 的内部回环连接。该问题不影响 JDBC、HTTP 协议或业务实现。

## 3. 目录

```text
src/main/java/bookstore/   Java 后端
web/                       前端页面
sql/                       建表、过程、演示数据
scripts/                   建库、编译、运行脚本
docs/                      需求和验证文档
```

## 4. 首次初始化

在项目根目录执行：

```powershell
.\scripts\init-db.ps1
```

脚本会：

1. 交互读取 MySQL 管理员口令。
2. 执行表结构、存储过程、演示数据和认证/退款/采购迁移。
3. 创建 `bookstore_app@localhost` 应用账户。
4. 只授予该账户 `SELECT`、`INSERT`、`UPDATE` 和 `EXECUTE`。
5. 为会话退出和过期清理单独授予 `app_session` 表的 `DELETE`。
6. 将随机生成的应用口令写入被 Git 忽略的 `.runtime\mysql-app-password`。
7. 生成演示账号 PBKDF2 散列和随机演示密码，密码写入 `.runtime\demo-credentials.txt`。

项目文件中不保存管理员口令，也不保存真实应用口令。

## 5. 编译与启动

```powershell
.\scripts\build.ps1
.\scripts\run.ps1
```

默认地址：`http://127.0.0.1:8080`

也可以指定端口：

```powershell
.\scripts\run.ps1 -Port 8090
```

## 6. API

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/health` | 数据库连接和版本 |
| GET | `/api/books?q=` | 按书名、ISBN、作者、出版社、关键词查询 |
| POST | `/api/auth/customer/login` | 顾客登录 |
| POST | `/api/auth/staff/login` | 员工登录 |
| POST | `/api/auth/register` | 顾客注册 |
| GET | `/api/auth/me` | 当前会话和 CSRF Token |
| POST | `/api/auth/logout` | 退出登录 |
| GET | `/api/customer/profile` | 当前顾客资料、信用和余额 |
| GET | `/api/customer/addresses` | 当前顾客地址 |
| GET | `/api/customer/orders` | 当前顾客订单、明细和物流 |
| POST | `/api/customer/recharge` | 顾客模拟在线充值并写入余额流水 |
| POST | `/api/orders` | 创建订单并预留库存 |
| POST | `/api/orders/{orderNo}/pay` | 付款，支持幂等键 |
| POST | `/api/orders/{orderNo}/cancel` | 取消并释放库存、退款 |
| POST | `/api/orders/{orderNo}/ship` | 将当前预留库存发货 |
| GET | `/api/admin/summary` | 管理看板汇总 |
| GET | `/api/admin/inventory` | 库存与最低库存预警 |
| GET | `/api/admin/orders` | 全部订单 |
| GET | `/api/admin/shortages` | 开放缺书记录 |
| GET | `/api/admin/suppliers` | 供应商 |
| GET | `/api/admin/purchase-orders` | 采购单及到货进度 |
| POST | `/api/admin/purchase-orders` | 由开放缺书生成采购单 |
| POST | `/api/admin/purchase-orders/{no}/receive` | 到货入库并分配缺货订单 |
| GET | `/api/admin/staff` | 员工账号列表，仅管理员 |
| POST | `/api/admin/staff` | 管理员创建员工，首次登录强制改密 |
| POST | `/api/admin/staff/{id}/status` | 启用或停用员工 |
| POST | `/api/admin/staff/{id}/role` | 调整员工角色 |
| POST | `/api/admin/staff/{id}/reset-password` | 重置员工密码并撤销会话 |
| POST | `/api/auth/change-password` | 员工修改自己的密码 |
| GET | `/api/admin/customers` | 顾客用户列表，管理员和销售角色可用 |
| POST | `/api/admin/customers/{id}/balance` | 调整顾客余额并记录流水 |
| POST | `/api/admin/customers/{id}/credit-level` | 调整顾客信用等级 |
| POST | `/api/admin/customers/{id}/status` | 启用或停用顾客账号 |
| POST | `/api/admin/customers/{id}/reset-password` | 重置顾客密码并强制下次改密 |

创建订单示例：

```json
{
  "addressId": 1003,
  "items": [
    { "bookId": 1007, "quantity": 2 },
    { "bookId": 1011, "quantity": 1 }
  ]
}
```

顾客身份从服务端会话取得，客户端不能通过修改 `customerId` 读取或操作他人订单。

## 7. 事务实现

创建订单使用 `READ COMMITTED` 和显式行锁：

1. 锁定顾客及信用策略。
2. 校验地址归属。
3. 按 `book_id` 升序锁定图书。
4. 按 `(book_id, location_id)` 升序锁定库存。
5. 计算折扣和金额快照。
6. 创建订单、明细和库存预留。
7. 对不足数量写入 `shortage_request`。
8. 任一步失败均回滚。

付款通过 `sp_record_payment`：

- 锁定顾客和订单。
- 先检查付款幂等键。
- 账户付款同时写入余额流水。
- 保证付款不超过剩余应付金额。

取消通过 `sp_cancel_sales_order`：

- 只允许未发货订单取消。
- 释放有效预留并写回库存。
- 将付款退回账户余额并写入退款记录。
- 相同取消幂等键不会重复退款。

发货：

- 锁定顾客、订单、明细、预留和库存。
- 未付款订单在信用额度允许时通过账户结算。
- 扣减在库量与预留量。
- 写入发货明细和 `SALE_OUT` 库存流水。
- 按累计发货量将订单更新为部分发货或已发货。

到货通过 `sp_receive_purchase_order_item`：

- 到货幂等键保证重复提交不重复入库。
- 增加在库量并写入 `PURCHASE_IN` 流水。
- 按缺书登记时间将新库存优先预留给等待订单。
- 满足数量后将缺书记录更新为 `FULFILLED`。

## 8. 前端原型

顾客端：

- 首页品牌区和图书检索。
- 图书目录、作者、ISBN、关键词、价格和可用库存。
- 顾客注册、登录、会话和 CSRF。
- 购物车、地址选择、折扣预览和结算。
- 个人订单、付款、取消退款和物流记录。

书店工作台：

- 员工登录和角色权限门禁。
- 管理员创建员工、启停、调整角色和重置密码。
- 新员工首次登录强制修改密码。
- 管理员和销售员调整顾客余额、信用等级、账号状态和重置密码。
- 图书品种、预留量、低库存和缺书指标。
- 库存表与最低库存预警。
- 订单列表、发货和取消操作。
- 开放缺书选择、采购单生成、到货登记和自动补预留。
- 库存预警中的“补货”按钮和员工主动补货表单。

原型截图：

- [顾客商城](frontend-auth-customer.png)
- [员工工作台](frontend-auth-staff.png)
- [员工管理](frontend-staff-management.png)
- [用户管理](frontend-admin-users.png)
- [未登录员工权限门禁](frontend-auth-admin.png)

## 9. 安全基线

- 前端不拼接 SQL；后端全部使用 `PreparedStatement`。
- 应用账户无建库、建表、删表和授权权限。
- 数据库口令只从环境变量或被忽略的运行时文件读取。
- 口令使用 PBKDF2-SHA256、随机盐和 120,000 次迭代。
- 会话令牌只以 SHA-256 散列保存，Cookie 使用 `HttpOnly` 和 `SameSite=Strict`。
- 所有认证写操作检查 `X-CSRF-Token`。
- 顾客订单接口验证订单归属，员工接口验证角色。
- 同一登录名 5 分钟内连续失败 5 次后返回 `429`，防止简单暴力尝试。
- 输入限制订单种类、数量和搜索长度。
- 页面输出经过 HTML 转义。
- 金额使用 `BigDecimal` 和 MySQL `DECIMAL`。

## 10. 当前限制与下一批工作

尚未接入的可选项和正式部署事项：

1. 邮件通知缺书顾客。
2. 自动月度信用调整。
3. 多库存地点的人工分区选择；当前发货按预留地点自动分配。
4. 外部支付网关和外部物流服务。
5. HTTPS、反向代理和正式域名部署。
6. 自动备份计划；当前已有可重复执行的备份恢复验证脚本。
