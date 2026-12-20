# A 阶段交接准备与本地验收

2026-12-15。以本地 `feat/stage1-foundation` 的 `2598ceb` 为代码基线，同步 12 月 13 日 `main` 的 `42ec5af`。合入 `feat/stage1-incident-core` 时保留了 B 的 E1–E5 与 X1，并在报表窗口内补入 E6。原始 [B 验收记录](VERIFICATION-B.md) 反映旧版数据，当前报表口径以 [验收清单](acceptance.md) 为准。

## 接入方式

1. 按 [README](../README.md#运行) 启动。新建的独立演示库依次执行 [schema.sql](../sql/schema.sql)、[seed.sql](../sql/seed.sql)。后者会重置演示账号、资产和规则，重复执行会重建固定演示单及关联记录，仅限独立演示库使用。
2. 从 seed.sql 开头获取演示口令。上报人 r1/r2、评估师 a1/a2、管理员 m1/m2。两字符演示名可登录，新注册用户名长度为 3–32。
3. dev 默认端口 9001。示例在 PowerShell 中执行，避免打印令牌。当前终端的 DEMO_PASSWORD 应设为演示口令。

```powershell
$api = 'http://localhost:9001/api'
$body = @{username='m1';password=$env:DEMO_PASSWORD} | ConvertTo-Json
$session = Invoke-RestMethod "$api/auth/login" -Method Post -ContentType 'application/json' -Body $body
$headers = @{Authorization="Bearer $($session.data.accessToken)"}
Invoke-RestMethod "$api/auth/profile" -Headers $headers
Invoke-RestMethod "$api/assets?page=1&size=20" -Headers $headers
Invoke-RestMethod "$api/severity-rules" -Headers $headers
```

## 接口与事务

- 01 健康，02–05 注册、登录、个人资料、改密，06–08 用户，09–12 资产，13–14 分级规则。请求及响应见 [API 契约](api.md)。
- `UserContext` 提供当前用户 ID 和数据库实时角色。B 仍需在工单服务中校验归属、状态和版本。引用停用资产的历史单保留关联。
- 账号、资产、分级规则、评分配置、模型配置和管理审计通过 [Mapper 接口](../src/main/java/com/g01/incident/mapper) 访问数据库。用户和资产列表使用 MyBatis-Plus 分页，讨论消息用 `BaseMapper.insert` 回填主键。加锁、条件更新、联表查询和配置写入集中在 [Mapper XML](../src/main/resources/mapper)。
- Spring 事务由服务层管理。修改账号先锁定最小主键行，再按 ID 锁定启用的管理员。四档分级规则按编码排序加锁。管理审计与业务变更同事务，只记录变化的字段。
- 资产及规则修改时，省略或传 null 的字段保持原值。可选文本可用空字符串清空。普通角色请求资产列表只会看到启用项。

## 复验

原验收环境为 Windows，OpenJDK 24.0.1 编译目标 Java 21，Maven 3.9.16，MySQL 8.4.13，REPEATABLE-READ，Node.js 24.14.0。未在 JDK 21 运行时单独复测。当前使用 MySQL 8.0.46 复验时，先执行 `mvn clean verify`，再运行以下脚本。脚本仅用本机回环地址，需空闲端口 33872、19327。它在 target 下新建隔离实例，模拟断库、恢复及触发器故障。仅在隔离开发环境运行。

```powershell
node scripts/qa-a.mjs 'D:\MySQL\MySQL Server 8.0\bin'
```

构建通过，合并后 36 项测试无失败。115 次 HTTP 请求覆盖 A 的 14 个接口及 B 的工单列表，详见[脱敏请求记录](qa-a.txt)。临时库从七表升级两次后保留 12 单，审计表初始为空。全新建库后重复执行种子脚本仍有 12 单、13 条评估，覆盖八种工单状态。报表窗口内 6 单、7 条评估、平均耗时 400 ms。

| 用例 | 实测结果 |
| --- | --- |
| QA-01 | 健康检查依次返回 200/UP、503/DOWN、200/UP。 |
| QA-02 | 注册默认 REPORTER，摘要为 BCrypt，规范化重名 40904，额外角色及超长口令 40001。 |
| QA-03 | 登录和本人资料正常，错误密码、停用、缺少及无效令牌 40101。过期令牌由 JWT 单元测试验证。 |
| QA-04 | 错误旧密码 40001。改密后旧令牌与旧密码失效，新密码保留尾部空格并成功登录。 |
| QA-05 | 角色变更即时生效，停用后重启用仍需登录。三次变更产生三条记录。 |
| QA-06 | 双管理员并发自停用和自降级，仅一方成功，另一方 40905。最终一名启用管理员，审计增加一条。 |
| QA-07 | 资产新增、修改、重复编码、固定编码、权限和停用可见性符合契约。重复停用未增加审计。 |
| QA-08 | 缺档、断档、重叠均为 40001。两档边界变化产生同请求 ID 的两条记录，历史定级快照不变。 |

故障注入覆盖 07、08、11、12、14。在隔离库中令审计插入违反非空约束，规则场景仅在第二个变更档位触发。五次均返回 HTTP 500、业务码 50000。对比前后用户角色、状态、令牌版本及更新时间，资产、四档规则、历史定级字段和审计内容，均无变化，审计保持 8 条。脚本移除测试触发器后再运行并发用例。

本次仅对 B 的工单列表做跨模块冒烟测试。停用资产对提单、预览、历史工单与复评的影响留给 QA-09。课程报告、部署与答辩材料随全系统集成完成。

## Issue #3 并发复测

2026-12-16 在 MySQL 8.4.13、REPEATABLE READ 下复测。mvn clean verify 通过 36 项测试，完整 scripts/qa-a.mjs 通过 115 次 HTTP 请求。

QA-06 在独立库中每轮恢复两名启用管理员及令牌版本，交替发起请求顺序。30 轮中 m1 自停用成功 16 次，m2 自降级成功 14 次。每轮恰好一方返回 200，另一方返回 HTTP 409 / 40905，无并发请求返回 500。逐轮核对仅保留一名启用管理员，失败方角色、状态和令牌版本不变，审计仅增加一条，操作者、目标和请求 ID 均与成功方一致。
