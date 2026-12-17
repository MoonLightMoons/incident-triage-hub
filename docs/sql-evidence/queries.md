# 查询计划与实测耗时（QA-29）

- 环境：MySQL 8.4.13，`REPEATABLE-READ`，`innodb_buffer_pool_size = 128 MB`，服务 `MySQL84`
- 数据量：基线 12 张工单（6 张统计样本 + 6 张窗口外样本）；压测时临时插入 2000 张工单，测完已删除
- 时间：2026-12-16
- 方法：`EXPLAIN` 看访问路径，`EXPLAIN ANALYZE` 取真实执行时间；均为服务端耗时，不含 HTTP 往返

## 1. 工单列表分页

### 管理员（无过滤条件）

```sql
SELECT i.id FROM biz_incident i WHERE 1=1
ORDER BY i.created_at DESC, i.id DESC LIMIT 20;
```

| 数据量 | 访问方式 | 额外操作 | 实测 |
| --- | --- | --- | --- |
| 12 行 | 覆盖索引 `idx_biz_incident_asset` | `Using index; Using filesort` | 0.052 ms |
| 2012 行 | 同上 | `Sort: i.created_at DESC, i.id DESC` | 0.414 ms |

**结论**：功能正确，但排序走的是内存排序。原因是现有索引没有以 `(created_at, id)` 为前缀的可用索引，`idx_biz_incident_asset` 只是恰好提供了覆盖列。
**优化建议（未实施，留作后续）**：新增 `KEY idx_biz_incident_created (created_at, id)`，可让管理员列表转为索引有序扫描，随数据增长收益明显。

### 上报人（可见范围注入）

```sql
SELECT i.id FROM biz_incident i WHERE i.reporter_id = 1
ORDER BY i.created_at DESC, i.id DESC LIMIT 20;
```

| 数据量 | 访问方式 | 实测 |
| --- | --- | --- |
| 12 行 | `idx_biz_incident_reporter`，`Backward index scan; Using index` | 0.030 ms |
| 2012 行 | 同上 | 0.028 ms |

**结论**：可见范围过滤在分页前完成，走覆盖索引反向扫描，数据量增长后耗时不变（最左前缀 + 排序方向一致）。

### 评估师（自己的 + 未认领池）

```sql
SELECT i.id FROM biz_incident i
WHERE (i.assignee_id = 3 OR (i.status = 'PENDING_TRIAGE' AND i.assignee_id IS NULL))
ORDER BY i.created_at DESC, i.id DESC LIMIT 20;
```

`type = ref_or_null`，使用 `idx_biz_incident_assignee`，`Using index condition; Using where; Using filesort`，12 行时 0.05 ms 量级。

## 2. 工单详情（单条 JOIN，验证无 N+1）

```sql
SELECT i.*, a.asset_name, r.real_name, s.real_name
FROM biz_incident i
JOIN biz_asset a ON a.id = i.asset_id
LEFT JOIN sys_user r ON r.id = i.reporter_id
LEFT JOIN sys_user s ON s.id = i.assignee_id
WHERE i.id = 1;
```

| 表 | 访问方式 | 行数 |
| --- | --- | --- |
| `i` | `const`（PRIMARY） | 1 |
| `a` | `const`（PRIMARY） | 1 |
| `r` | `const`（PRIMARY） | 1 |
| `s` | `const`（PRIMARY） | 1 |

实测 0.0003 ms，4 张表全部主键常量查找，**不存在逐条回表**。

**单次详情请求的 SQL 条数**：详情主查询 1 条 + 评估历史 `COUNT` 1 条 + 评估历史分页 1 条 = **共 3 条**（评估历史为独立分页，属预期设计，不是 N+1）。

## 3. 时间轴（两表合并分页）

```sql
SELECT t.* FROM (
  SELECT 'STATUS' e, l.id, l.created_at FROM biz_incident_status_log l WHERE l.incident_id = 1
  UNION ALL
  SELECT 'ACTION', a.id, a.created_at FROM biz_incident_action a WHERE a.incident_id = 1
) t ORDER BY t.created_at, t.e, t.id LIMIT 20;
```

| 分支 | 访问方式 | 实测 |
| --- | --- | --- |
| `biz_incident_status_log` | `ref`，`idx_biz_incident_status_log_incident`，`Using index` | 0.16 ms（合计） |
| `biz_incident_action` | `ref`，`idx_biz_incident_action_incident`，`Using index` | 同上 |

**结论**：两个分支都走复合索引 `(incident_id, created_at, id)`，派生表只有 7 行；合并与排序在数据库侧完成，不会把全量记录拉到应用内存。**单次时间轴请求固定 2 条 SQL**（`COUNT` + 分页查询）。

## 4. 统计报表

### 等级分布

```sql
SELECT final_severity, status, COUNT(*), AVG(impact_score) FROM biz_incident
WHERE created_at >= ? AND created_at < ? AND final_severity IS NOT NULL
GROUP BY final_severity, status;
```

`type = range`，使用 `idx_biz_incident_stats (created_at, final_severity, status)`，`Using index condition; Using temporary`，12 行时 0.39 ms。

### AI 定级一致率

```sql
SELECT COUNT(*), SUM(CASE WHEN final_severity = ai_severity THEN 1 ELSE 0 END)
FROM biz_incident
WHERE created_at >= ? AND created_at < ? AND final_severity IS NOT NULL;
```

| 数据量 | 访问方式 | 实测 |
| --- | --- | --- |
| 12 行 | `range`，`idx_biz_incident_stats` | 0.012 ms |
| 2012 行（3 天窗口） | 同上，`Index range scan` | 0.626 ms |

### 高风险资产 Top 5

```sql
SELECT a.id, COUNT(*) c FROM biz_incident i JOIN biz_asset a ON a.id = i.asset_id
WHERE i.status NOT IN ('REJECTED','CANCELLED') GROUP BY a.id ORDER BY c DESC, a.id LIMIT 5;
```

| 数据量 | 访问方式 | 实测 |
| --- | --- | --- |
| 12 行 | `i` 全表扫 + `a` 主键 `eq_ref`，`Using temporary; Using filesort` | 0.066 ms |
| 2012 行 | 同上，流式聚合 | 1.81 ms |

**结论**：`status NOT IN (...)` 无法利用索引，按全表扫 + 聚合执行；在 2000 行量级仍是毫秒级，但**数据量到十万级时需要改写**（例如把异常终态单独标记成一列，或改为 `status IN ('PENDING_TRIAGE','TRIAGED','IN_PROGRESS','PENDING_VERIFY','RESOLVED','CLOSED')`）。

## 5. 汇总

| 查询 | 12 行 | 2012 行 | 是否退化 |
| --- | --- | --- | --- |
| 管理员列表 | 0.052 ms | 0.414 ms | 轻微（内存排序） |
| 上报人列表 | 0.030 ms | 0.028 ms | 否 |
| 详情联查 | 0.0003 ms | — | 否（常量查找） |
| 时间轴 | 0.16 ms | — | 否 |
| 报表-一致率 | 0.012 ms | 0.626 ms | 否（范围索引） |
| 报表-高风险资产 | 0.066 ms | 1.81 ms | 与总量线性相关 |

所有接口都是**固定条数 SQL**（列表 2 条：`COUNT` + 分页；详情 3 条：主查询 + 评估 `COUNT` + 评估分页；时间轴 2 条：`COUNT` + 分页；报表各 1 条），条数与数据量无关，不存在按行回表或按行查询的 N+1 模式。
