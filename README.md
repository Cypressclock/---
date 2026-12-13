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

## 综合实验报告与交付文档（实验15/16/17）

- [综合实验报告（模板十二章）](docs/综合实验报告.md)
- [课后习题与思考题答案（实验15/16）](docs/课后习题与思考题答案.md)
- [需求追踪矩阵](docs/requirements-traceability.md)
- [B 独立验证记录](docs/b-verification-record.md)
- [一键启动脚本](一键启动.bat)（双击编译+启动+打开浏览器，访问 http://127.0.0.1:8091 ）

## 可运行前端原型

![顾客商城原型](docs/frontend-auth-customer.png)

顾客端包含注册登录、资料与地址维护、图书搜索、购物车、折扣结算、付款、取消退款和目录外缺书询价；书店工作台包含角色授权、库存预警、订单发货、顾客收款与信用调整、缺书登记与转采购、供应商供书目录、丛书与新书维护、到货入库和缺货优先分配。启动服务后访问：

```text
http://127.0.0.1:8091
```

Windows 双击 `一键启动.bat` 即可编译、启动、建立 WSL 数据库通道并打开浏览器。首次初始化仍依次执行：

```powershell
.\scripts\init-db.ps1
.\scripts\build.ps1
.\scripts\run.ps1
```

Windows 端连接 WSL2 MySQL 时，`一键启动.bat` 会调用 `tools/db-tunnel.mjs`，把 `127.0.0.1:13306` 转发到 WSL 内的 `127.0.0.1:3306`。

数据库管理员口令仅用于初始化，不会写入仓库。初始化会创建最小权限应用账户，并将随机应用口令保存到 Git 忽略的 `.runtime` 目录。
演示账号和随机演示密码保存在 `.runtime\demo-credentials.txt`，同样不会提交。

## 项目基线

- 数据库：MySQL 8.0+（本机补充验证使用 WSL2 MySQL 9.3.0）
- 字符集：`utf8mb4`
- 应用技术：Java 17 及以上、JDBC
- 版本控制：Git

## 当前实现

当前覆盖供书目录、库存、采购、供应商、客户信用、订单、支付、分批发货、取消退款、网上查询、登录授权和采购补货。应用包含 29 张业务表、3 个视图、2 个触发器和 4 个存储过程。本轮补充了顾客资料编辑、地址增改与软删除、后台收款和信用调级、目录外缺书询价、供应商供书目录，以及新书直接录入丛书和默认供应商信息。

已验证：

- 顾客、员工会话和角色授权。
- PBKDF2 口令散列、CSRF、跨顾客访问阻止。
- 最后库存双会话并发预留。
- 重复付款、重复取消和重复到货幂等。
- 5 万订单索引前后执行计划与耗时。
- 逻辑备份、异库恢复和 22 张核心表校验和。
- AI SQL 候选缺陷识别与固定数据回归。

可选项邮件通知、自动月度信用调整和库存位置示意图尚未接入。

## 本地状态

本批文件仅保存在工作区，未执行 `git add` 或 `git commit`。

E-R 图可由以下命令重新生成：

```powershell
node tools/render_er.mjs docs/er-diagram.mmd docs/er-diagram.svg
```
