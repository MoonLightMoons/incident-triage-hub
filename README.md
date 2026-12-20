# Incident Triage Hub｜事件分级与影响评估助手

面向高校信息中心与企业 IT 运维团队的 Java Web 课设（T12）。支持事件上报、AI 辅助定级、处置、验证、归档与统计；外部模型不可用时使用本地规则。

Java 21 后端已实现 [38 个接口](docs/api.md)，支持三类角色、双引擎与多轮 AI 研判讨论、可配置本地评分/LLM 参数及三张报表。[Vue 前端](docs/frontend.md) 提供工单队列与详情并排布局。查看[后端回归结果](docs/qa-report.md)。

## 演示登录账号

以下账号由 [sql/seed.sql](sql/seed.sql) 创建，仅供隔离的开发和演示环境使用。启动前后端后，打开 [本地工作台](http://localhost:5173) 登录。

| 角色 | 用户名（任选一个） | 初始密码 |
| --- | --- | --- |
| 上报人 | `r1`、`r2` | `Passw0rd!2026` |
| 评估师 | `a1`、`a2` | `Passw0rd!2026` |
| 管理员 | `m1`、`m2` | `Passw0rd!2026` |

数据库连接账号另存于本机项目根目录的 `.env`，分别对应 `DB_USERNAME` 和 `DB_PASSWORD`。请勿将真实凭据提交到 Git。

## 文档

| 文档 | 内容 |
| --- | --- |
| [需求](docs/requirements.md) | 功能、权限、状态机和统计规则 |
| [后端设计](docs/backend.md) | 工程、数据库、事务、AI 与配置 |
| [数据库设计](docs/database-design.md) | ER 图、11 张表结构、索引与约束说明 |
| [API 契约](docs/api.md) | 39 个接口、字段及错误码 |
| [接口测试集合](docs/incident-triage-hub.postman_collection.json) | Postman / Apifox 可导入测试集（主流程、异常、越权） |
| [前端设计](docs/frontend.md) | 页面与交互 |
| [实施计划](docs/plan.md) | 三人职责、开发顺序、交接与交付 |
| [验收清单](docs/acceptance.md) | 30 个用例及 MySQL 实验 |

后端按 A（账号、主数据）→ B（工单）→ C（AI、统计）接力；此外 A 负责部署和报告，B 负责验收和数据库实验，C 负责全部前端。

## 运行

当前可启动后端，数据库脚本已统一汇总为 [sql/schema.sql](sql/schema.sql) 与 [sql/seed.sql](sql/seed.sql) 两个文件。**仅空库或明确可重置的演示库可执行 `schema.sql`，脚本会重建全部 11 张表。**

1. 安装 Java 21、Maven、MySQL 8.0.46 及Node.js 24、pnpm 11。建立独立开发库，使用 MySQL 客户端执行 `SOURCE sql/schema.sql;`、`SOURCE sql/seed.sql;`。
2. 在项目根目录配置 `.env`。已有文件直接编辑，首次创建可复制 [.env.example](.env.example)。填写 `DB_URL`（JDBC 地址）、`DB_USERNAME`、`DB_PASSWORD`，按需配置 `JWT_SECRET` 和外部模型。已初始化的远程库可直接连接，无需启动本地 MySQL 或重新执行 SQL。

   从项目根目录启动后端时，Spring Boot 自动读取工作目录的 `.env`。IDE 的工作目录也应设为项目根目录。每行写 `KEY=value`，不加引号或 `export`，反斜杠写成 `\\`。同名系统环境变量优先。修改后重启后端即可，无需重新打包。请勿提交 `.env`。

   ```powershell
   mvn clean verify
   java -jar target/incident-triage-hub.jar
   ```

3. 确认 `GET /api/health` 为 UP。后端可通过 Knife4j 或 API 客户端独立验证。前端开发服务器将 `/api` 转发到本机 9001 端口。在另一终端执行以下命令。

   ```powershell
   cd frontend
   pnpm install --frozen-lockfile
   pnpm dev
   ```

4. 打开 Vite 输出的地址（默认 `http://localhost:5173`），登录三类演示账号完成[工单主线](docs/requirements.md#4-工单生命周期)。发布时前端执行 `pnpm build`，后端使用 prod，按[打包约定](docs/backend.md#5-配置与打包)部署。

## 后端联调

未配置模型时使用本地规则。启用外部模型时，通过环境变量设置 `AI_BASE_URL`（含版本路径，例如 `https://example.org/v1` 或 `http://127.0.0.1:11434/v1`）、`AI_API_KEY` 和 `AI_MODEL`。应用追加 `/chat/completions`，不要重复填写。连接和读取超时默认分别为 2000、5000 毫秒，支持 HTTP 与 HTTPS 及 Spring AI 默认重试。

在项目根目录执行 `mvn clean verify`，再用 Node.js 24 运行 `node scripts/qa-a.mjs --wslc`。使用 Docker 时将参数换成 `--docker`，也可传入本机 MySQL 的 bin 目录。脚本需要端口 33872、19327 空闲，会创建独立的 MySQL 8.0.46 测试实例和本地模拟模型，验证断库恢复、权限、并发、配置审计及讨论记录。容器模式结束后自动移除测试容器。

## 快速开始（本地开发）

环境要求：**JDK 21 及以上**、Maven 3.9+、**MySQL 8.0.46**。低于 JDK 21 直接编译失败（工程启用了 21 的语法特性）。

```powershell
# 0. 若终端提示找不到 mysql / mvn，先确认可执行文件在 PATH 中
#    Windows 下 MySQL 的 bin 目录不在 PATH 是常见情况，按实际安装路径追加：
$env:Path += ";C:\Program Files\MySQL\MySQL Server 8.0\bin"   # 或 D:\MySQL\MySQL Server 8.0\bin
#    未安装 Maven 时，可在 IDE 的 Maven 面板执行 clean + verify，或安装后重开终端使 PATH 生效。

# 1. 建库并初始化（顺序固定：先 schema 后 seed；seed 会重建指定演示工单，仅限独立演示库）
mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS incident_triage_dev DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
mysql -uroot -p --default-character-set=utf8mb4 incident_triage_dev -e "source sql/schema.sql"
mysql -uroot -p --default-character-set=utf8mb4 incident_triage_dev -e "source sql/seed.sql"

# 2. 首次创建配置文件，按实际数据库账号和密码编辑后保存
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
notepad.exe .env

# 3. 构建与测试
mvn clean verify

# 4. 启动（Windows 控制台默认 GBK，先切 UTF-8 代码页，日志中文才不乱码）
chcp 65001 | Out-Null
java -jar target/incident-triage-hub.jar

# 5. 验证（期望 code=200、data.status=UP）
#    用 curl.exe 而非 Invoke-RestMethod：PowerShell 5.1 遇到 503 会抛异常、看不到响应体
curl.exe -s http://localhost:9001/api/health
```

要点：

- **端口**：`dev` profile 默认 **9001**（Windows 的 8080 位于系统保留端口段，绑定会报 10013），可用 `SERVER_PORT` 覆盖。
- **接口文档**：dev 环境 Knife4j 位于 `http://localhost:9001/doc.html`。
- **生产部署**：`SPRING_PROFILES_ACTIVE=prod`，`JWT_SECRET` 必须注入（Base64 编码、解码后 ≥32 字节，未注入则启动失败）；只执行 `schema.sql`，**不得执行 `seed.sql`**。
- **时间口径**：库内 `DATETIME(6)` 按 UTC 语义存储，服务层取当前时间须注入 `Clock`（见 `TimeConfig`），禁止直接 `LocalDateTime.now()`。
- **日志编码**：Windows 控制台默认代码页为 GBK（936），而 Spring Boot 的 logback 控制台输出默认是 UTF-8，不处理时日志中文乱码（表现为 `鏈彂鐜?` 之类）。

  注意 **`-Dstdout.encoding=GBK` 不能解决这个问题**：该参数只影响 `System.out`，而日志走 logback 自己的字符集——`CONSOLE_LOG_CHARSET = ${CONSOLE_LOG_CHARSET:-${file.encoding:-UTF-8}}`，JDK 18+ 的 `file.encoding` 恒为 UTF-8（JEP 400），所以日志始终按 UTF-8 输出。两种正确做法，任选其一：

  ```powershell
  # 做法 A（推荐）：把控制台切到 UTF-8，与日志输出一致，不改任何 JVM 参数
  chcp 65001 | Out-Null
  java -jar target\incident-triage-hub.jar

  # 做法 B：让 logback 按 GBK 输出（适合必须保留 GBK 控制台的场景）
  java "-DCONSOLE_LOG_CHARSET=GBK" -jar target\incident-triage-hub.jar
  ```

  **PowerShell 下给 JVM 传 `-D` 参数必须加引号**，否则报 `错误: 找不到或无法加载主类 .encoding=GBK`——PowerShell 会在 `-Dxxx` 处把参数劈成两段，后半截被当成主类名（已在 PowerShell 5.1 + OpenJDK 24 实测复现）。

  Linux / 容器环境均为 UTF-8，无需上述处理。
- **端口占用**：若报 `Web server failed to start. Port 9001 was already in use`，用 `Get-NetTCPConnection -State Listen -LocalPort 9001 | Select-Object OwningProcess` 查出 PID 后 `Stop-Process -Id <PID> -Force`。
- **数据库口令**：将 `.env` 中的 `change-me` 替换为实际数据库口令，否则数据库连接失败，`/api/health` 返回 `DOWN`。

### 确认 MySQL 服务端版本

开发、联调和验收统一使用 **MySQL 8.0.46**。连接目标实例后执行以下查询，版本应为 `8.0.46` 或带发行版后缀的 `8.0.46-…`。

```sql
SELECT VERSION(), DATABASE(), @@transaction_isolation;
```

Java 驱动沿用 `mysql-connector-j:8.4.0`。运行 B 的验收脚本前，将 `mysql.exe` 所在目录加入 PATH，或通过 `QA_MYSQL_EXE` 指定可执行文件的完整路径。

切换本地版本时请新建独立实例和数据目录。已有数据先备份，`schema.sql` 会删除并重建项目表。共享联调库仅用于业务联调，空库重建、并发和故障注入实验在独立验收库执行。

### 多人开发的数据库约定

**数据库各自本地独立，不共享同一实例。** 这不是网络限制问题，而是流程要求：验收标准要求「从空库执行 `schema.sql` 与 `seed.sql` 初始化」，共享库会导致数据互相覆盖、统计复算样本被污染、并发用例（QA-06）偶发失败。

- 每名成员按上面「快速开始」在本机建库。`schema.sql` 与幂等的 `seed.sql` 保证各人初始数据完全一致。
- 部署服务器上的库（含 `192.168.2.4`）仅用于部署验证与答辩演示，不对团队开放日常开发。
- 确需临时共享时，走 Tailscale 组网访问私网地址，并为**每名成员单独建账号**：禁止共用 `root`，禁止授予 `DROP`。
- 连接不同实例只需覆盖 `DB_URL` 环境变量；代码与文档默认值（`127.0.0.1:3306`）无需改动。
