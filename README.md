# 网上书店管理系统

数据库系统原理课程设计项目。当前已形成可运行的数据库应用原型，本目录内容尚未提交到远程仓库。

## 第一批交付物

- [需求规格与追踪矩阵](docs/requirements.md)
- [数据字典](docs/data-dictionary.md)
- [E-R 图源文件](docs/er-diagram.mmd)
- [E-R 图](docs/er-diagram.svg)
- [E-R 图 PNG 预览](docs/er-diagram.png)
- [数据库结构与基础数据](sql/01_schema.sql)
- [核心事务设计](docs/transaction-design.md)
- [第一批验证记录](docs/verification-record.md)
- [实现与运行说明](docs/implementation-guide.md)
- [安全、并发、性能与恢复验证](docs/advanced-verification.md)
- [AI 辅助 SQL 验证](docs/ai-validation.md)

## 可运行前端原型

![顾客商城原型](docs/frontend-auth-customer.png)

顾客端包含注册登录、图书搜索、购物车、折扣结算、付款和取消退款；书店工作台包含角色授权、库存预警、订单发货、缺书转采购、到货入库和缺货优先分配。启动服务后访问：

```text
http://127.0.0.1:8080
```

首次使用依次执行：

```powershell
.\scripts\init-db.ps1
.\scripts\build.ps1
.\scripts\run.ps1
```

数据库管理员口令仅用于初始化，不会写入仓库。初始化会创建最小权限应用账户，并将随机应用口令保存到 Git 忽略的 `.runtime` 目录。
演示账号和随机演示密码保存在 `.runtime\demo-credentials.txt`，同样不会提交。

## 项目基线

- 数据库：MySQL 8.4 LTS，兼容仍受支持的 MySQL 8.0
- 字符集：`utf8mb4`
- 应用技术：Java 17 及以上、JDBC
- 版本控制：Git

## 当前实现

当前覆盖供书目录、库存、采购、供应商、客户信用、订单、支付、分批发货、取消退款、网上充值、网上查询、登录授权、员工管理、用户管理和采购补货。应用包含 31 张业务表、3 个视图、2 个触发器和 4 个存储过程。

已验证：

- 顾客、员工会话和角色授权。
- PBKDF2 口令散列、CSRF、跨顾客访问阻止。
- 最后库存双会话并发预留。
- 重复付款、重复取消和重复到货幂等。
- 5 万订单索引前后执行计划与耗时。
- 逻辑备份、异库恢复和 25 张核心表校验和。
- AI SQL 候选缺陷识别与固定数据回归。

可选项邮件通知、自动月度信用调整和库存位置示意图尚未接入。

## 本地状态

项目由小组 Git 仓库维护。不要将 `.runtime` 中的随机口令、演示凭据、备份文件或其他本地密钥提交到版本库。

## 安全与备份检查

服务和演示数据库初始化后，可执行只读目录查询的 SQL 注入回归检查：

```powershell
.\scripts\run-sql-injection-check.ps1
```

逻辑备份恢复脚本会在 `.sql` 备份旁生成 `.sha256` 文件并在恢复前校验。备份复制到其他位置后，可单独复核：

```powershell
.\scripts\verify-backup-checksum.ps1 -BackupFile .\.runtime\backups\online_bookstore-<时间戳>.sql
```

测试步骤及当前验证状态见 `docs/advanced-verification.md`。

E-R 图可由以下命令重新生成：

```powershell
node tools/render_er.mjs docs/er-diagram.mmd docs/er-diagram.svg
```
