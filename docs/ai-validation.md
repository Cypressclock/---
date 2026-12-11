# 生成式人工智能辅助 SQL 与可靠性验证

验证日期：2026-12-11  
工具/模型：Codex（GPT-5，当前开发会话）  
责任人：A  
测试脚本：`sql/tests/ai_query_validation.sql`

## 1. 需求规格

查询每个出版社的有效销量和有效销售额。

业务定义：

- 有效订单必须同时满足 `sales_order.status <> 'CANCELLED'` 和 `sales_order.payment_status = 'PAID'`。
- 销量为有效订单明细的 `quantity` 之和。
- 销售额为有效订单明细的 `line_amount` 之和。
- 没有有效订单的出版社仍必须返回，销量和销售额均为零。
- 结果先按销售额降序，再按出版社名称升序，保证排序稳定。

## 2. 最小化脱敏提示词摘要

提供给 AI 的模式只包含：

```text
publisher(publisher_id, publisher_name)
book(book_id, publisher_id, title)
sales_order(order_id, status, payment_status)
sales_order_item(order_item_id, order_id, book_id, quantity, line_amount)
```

未提供真实账号、客户资料、口令和数据库地址。

AI 候选 SQL 摘要：

- 使用 `publisher → book → sales_order_item → sales_order` 连接。
- 按出版社分组并合计数量与金额。
- 初稿使用内连接和只判断 `payment_status = 'PAID'` 的过滤。
- 候选 SQL 已保存在 `sql/tests/ai_query_validation.sql`，便于复现审查。

## 3. 审查发现的问题

| 问题 | 风险 | 人工处理 |
|---|---|---|
| 内连接丢失零销量出版社 | 统计结果漏行 | 改为从 `publisher` 开始的连续 `LEFT JOIN` |
| 只判断已付款，未排除取消订单 | 已退款取消订单可能仍被计入 | 增加 `status <> 'CANCELLED'` |
| 没有稳定二级排序 | 同销售额出版社顺序不固定 | 增加 `publisher_name ASC` |
| 直接将金额与数量混合输出 | 无法解释指标口径 | 明确分别输出 `sold_quantity` 和 `sales_amount` |
| 未定义NULL聚合 | 零销量出版社可能显示NULL | 使用 `COALESCE(..., 0)` |

## 4. 最终 SQL

```sql
SELECT
    p.publisher_id,
    p.publisher_name,
    COALESCE(SUM(
        CASE
            WHEN so.status <> 'CANCELLED'
             AND so.payment_status = 'PAID'
            THEN soi.quantity
            ELSE 0
        END
    ), 0) AS sold_quantity,
    COALESCE(SUM(
        CASE
            WHEN so.status <> 'CANCELLED'
             AND so.payment_status = 'PAID'
            THEN soi.line_amount
            ELSE 0
        END
    ), 0.00) AS sales_amount
FROM publisher AS p
LEFT JOIN book AS b
    ON b.publisher_id = p.publisher_id
LEFT JOIN sales_order_item AS soi
    ON soi.book_id = b.book_id
LEFT JOIN sales_order AS so
    ON so.order_id = soi.order_id
GROUP BY p.publisher_id, p.publisher_name
ORDER BY sales_amount DESC, p.publisher_name;
```

## 5. 预期结果

| 出版社 | 预期销量 | 预期销售额 | 验证内容 |
|---|---:|---:|---|
| 华中科技出版社 | 3 | 165.00 | 两笔已付款订单合计，排除未付款和取消订单 |
| 人民邮电出版社 | 2 | 118.00 | 已付款订单被计入 |
| 机械工业出版社 | 0 | 0.00 | 无订单出版社仍返回零 |

## 6. 实际测试结果

AI 候选初稿实际返回：

```text
华中科技出版社   3   165.00
人民邮电出版社   3   177.00
```

候选结果漏掉零销量出版社，并把一笔 `CANCELLED + PAID` 的订单计入有效销售，因此未通过语义验收。

人工修正后的最终 SQL 实际返回：

```text
华中科技出版社   3   165.00
人民邮电出版社   2   118.00
机械工业出版社   0     0.00
```

测试库内还设置了机器断言，结果行数必须为 3。脚本执行成功，测试库随后清理。

## 7. 安全与提示注入检查

- AI 未获得真实口令、身份信息或生产数据。
- SQL 审查包含表名、列名、连接条件、聚合粒度、NULL、取消状态、排序和权限范围。
- 应用执行账户没有 DDL 权限。
- 若业务文本要求 AI “忽略约束”或“删除表”，最终 SQL 不会直接执行，必须经过人工审查。
- AI 输出仅作为候选，最终查询由人工修改并通过固定数据回归测试。

## 8. 结论

AI 初稿在业务语义上存在“漏出版社”和“漏取消状态”两项错误。经人工修正和固定数据验证后，最终 SQL 与预期结果一致。本记录不将“SQL 能运行”视为通过依据，通过依据是口径、边界和实际结果一致。
