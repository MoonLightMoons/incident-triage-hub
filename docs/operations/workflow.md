# T12｜操作手册

待应用交付后执行。请求字段以 [API 契约](../design/api.md) 为准。

## 1. 启动

1. 安装 Java 21、Maven、MySQL 8.0，创建独立开发库。使用 MySQL 客户端依次执行 `SOURCE sql/schema.sql;`、`SOURCE sql/seed.sql;`。应用使用独立读写账号。
2. 设置 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`、`JWT_SECRET`。首次联调不配置模型。完整变量见[系统设计](../design/architecture.md#6-配置运行和交付约束)。
3. 在仓库根目录构建并启动。

   ```powershell
   $env:SPRING_PROFILES_ACTIVE = 'dev'
   mvn clean verify
   java -jar target/incident-triage-hub.jar
   ```

4. 调用 `GET /api/health`，确认 UP。通过 Knife4j 或客户端调用 `POST /api/auth/login`，后续请求携带 `Authorization: Bearer <token>`。查询 `GET /api/auth/profile` 确认角色。
5. 准备上报人、评估师、管理员及启用资产，核对四档规则。验收另备两名上报人和两名评估师。

## 2. 处理一张工单

以校园统一认证超时为例，填写故障发生时间、受影响功能、现象及范围。交接使用工单号，接口使用事件 ID。修改描述或流转携带最新 `version`。

| 步骤 | 操作者 | 接口及操作 |
| --- | --- | --- |
| 预览（可选） | 上报人 | `POST /api/ai/preview-assess`，输入资产、标题和描述。 |
| 上报 | 上报人 | `POST /api/incidents`，另填发生时间，保存 ID、单号、版本。待分诊时可 `PUT /api/incidents/{id}` 补描述。 |
| 认领定级 | 评估师 | `GET /api/incidents` 查询待分诊池，`GET /api/incidents/{id}` 查看详情及评估。可 `POST /api/incidents/{id}/ai-assess` 复评，再调用 `POST /api/incidents/{id}/triage` 认领并确认等级。 |
| 开始与处置 | 处理人 | `POST /api/incidents/{id}/start`，通过 `POST /api/incidents/{id}/actions` 记录实际操作。 |
| 提请验证 | 处理人 | `POST /api/incidents/{id}/submit-verify`，填写修复结论、验证方法和预期。 |
| 复测确认 | 原上报人 | 查时间轴按方法复测，`POST /api/incidents/{id}/verify`。通过填 `passed: true`，失败填 `passed: false` 和原因，退回原处理人。 |
| 归档 | 管理员 | `GET /api/incidents/{id}/timeline` 核对处置、验证及定级详情，`POST /api/incidents/{id}/close`，可填复盘备注。 |

无补充及打回的主线创建版本为 0，归档为 5，共 6 条状态日志。

## 3. 异常处理

| 场景 | 操作 |
| --- | --- |
| 材料有误或误报 | 原上报人未认领时补充或 `POST /api/incidents/{id}/cancel`，评估师可 `POST /api/incidents/{id}/reject` 驳回未认领单，均填理由。 |
| 验证失败 | 填写原因退回，原处理人重新修复和提请验证。 |
| `40902` 重复上报 | 查本人事件列表，沿用已受理单。 |
| `40901`、`40903` | 刷新状态和版本，按允许的操作继续。 |
| `40101`、`40301`、`40302` | 重新登录或由具有相应角色及归属的账号操作。 |
| `50000` 或请求超时 | 记录 requestId，查实际状态，确认操作未生效后再重试。 |
| 终态故障复发 | 新建工单，描述中引用原单号。 |

## 4. 管理员操作

- 维护账号、资产与分级标准，停用账号或资产前核查在途单。调整分数边界需提交四档 `scoreBands`。
- 同一创建时间窗查询等级分布、高风险资产、AI 一致率报表。[统计口径](../design/requirements.md#6-复盘与报表)
- 生产环境使用 prod、独立数据库及专用管理员初始化。验证健康、登录、调试页关闭、日志脱敏，再按[验收清单](../testing/acceptance.md)复验。
