# Incident Triage Hub｜事件分级与影响评估助手

面向高校信息中心与企业 IT 运维团队的事件分级与应急处置后端系统。系统围绕“上报人提单 → 评估师参考 AI 建议人工定级与处置 → 原上报人复测验证 → 管理员复盘归档”构建完整闭环；在未配置外部模型或模型服务不可用时，自动切换至本地规则引擎，确保核心工单流程稳定流转。

**项目状态：阶段一（工程骨架与数据库基线）已交付，接口开发进行中。** 设计规范以 `docs/` 为准；可运行的 Spring Boot 工程、数据库脚本与自动化测试已提交至 `feat/stage1-foundation` 分支。当前对外可用端点仅 `GET /api/health`，其余 31 个接口按分工阶段推进。

| 查阅场景 | 核心文档与内容概要 |
| --- | --- |
| 明确业务边界、角色权限与异常处理规则 | [需求规格](docs/REQUIREMENTS.md)：系统边界、角色定义、状态流转、智能评估、统计口径与验收条件。 |
| 制定排期、并行开发与阶段交付计划 | [实施计划](docs/IMPLEMENTATION.md)：开发顺序、三人模块分工、联调节点与阶段完成标志。 |
| 实现数据库表结构、事务控制与模块分层 | [系统设计方案](docs/PLAN.md)：7 张核心表、乐观锁并发、SQL 检索、AI 适配与运行环境配置。 |
| 开发、联调或调用 HTTP 接口 | [API 契约](docs/API.md)：32 个接口的方法与路径、权限要求、入参约束、响应结构及错误码。 |
| 本地启动服务并走通完整工单流转 | [操作手册](docs/WORKFLOW.md)：环境初始化、按角色交接工单、异常恢复指引与管理员日常操作。 |
| 执行集成测试、联调回归与答辩准备 | [验收清单](docs/ACCEPTANCE.md)：30 个验收用例、统计复算固定样本与交付检查项。 |

首个开发里程碑：**从空库初始化，在不配置外部模型的情况下，走通一张工单从 `PENDING_TRIAGE` 到 `CLOSED` 的完整主线。**

---

## 快速开始（本地开发）

环境要求：**JDK 21 及以上**、Maven 3.9+、**MySQL 8.4（团队统一版本 8.4.13）**。低于 JDK 21 直接编译失败（工程启用了 21 的语法特性）。

```powershell
# 0. 若终端提示找不到 mysql / mvn，先确认可执行文件在 PATH 中
#    Windows 下 MySQL 的 bin 目录不在 PATH 是常见情况，按实际安装路径追加：
$env:Path += ";C:\Program Files\MySQL\MySQL Server 8.4\bin"   # 或 D:\MySQL\MySQL Server 8.4\bin
#    未安装 Maven 时，可在 IDE 的 Maven 面板执行 clean + verify，或安装后重开终端使 PATH 生效。

# 1. 建库并初始化（顺序固定：先 schema 后 seed；seed 幂等，可重复执行）
mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS incident_triage_dev DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
mysql -uroot -p --default-character-set=utf8mb4 incident_triage_dev -e "source sql/schema.sql"
mysql -uroot -p --default-character-set=utf8mb4 incident_triage_dev -e "source sql/seed.sql"

# 2. 环境变量（可参照 .env.example）
$env:SPRING_PROFILES_ACTIVE = 'dev'
$env:DB_URL      = 'jdbc:mysql://127.0.0.1:3306/incident_triage_dev?serverTimezone=UTC&useSSL=false&characterEncoding=utf8&allowPublicKeyRetrieval=true'
$env:DB_USERNAME = 'root'
$env:DB_PASSWORD = '你的口令'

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
- **演示账号**：`r1`/`r2`（上报人）、`a1`/`a2`（评估师）、`m1`/`m2`（管理员），口令统一 `Passw0rd!2026`，**仅限隔离的开发环境**。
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
- **演示账号口令**：README 与 `.env.example` 里的 `你的口令` / `change-me` 均为占位符，必须替换为真实口令，否则应用能启动但数据库连接失败，`/api/health` 返回 `DOWN`。

### MySQL 版本（统一 8.4.13）与注意事项

团队统一数据库版本为 **MySQL 8.4.13**（8.4 LTS 线，四段式版本号 `8.4.13.1`）。驱动锁定 `mysql-connector-j:8.4.0`——Connector/J 的 8.4 版本线只有一个发行版，服务整个 8.4.x 系列，因此无需随补丁号调整；Spring Boot 3.3.5 默认托管 8.3.0，已在 `pom.xml` 显式升级。

**确认服务端精确版本**（8.4.13 起 `VERSION()` 只返回三段，更新号需用 `VERSION_WITH_UPDATE()`）：

```powershell
mysql -uroot -p -e "SELECT VERSION() AS compatibility, VERSION_WITH_UPDATE() AS exact, @@port AS port, @@datadir AS datadir;"
# 期望 exact = 8.4.13.1
```

同时确认客户端与服务端指向同一版本（同一台机器装过多版本时容易混用）：

```powershell
mysql --version                                                  # 客户端版本
(Get-CimInstance Win32_Service -Filter "Name='MySQL80'").PathName # 服务实际使用的 mysqld 路径
```

以下是相对 8.0 的差异，只有第一条会实际卡住连接：

1. **`mysql_native_password` 在 8.4 默认已关闭。** 从 8.0 升级上来的旧账号若仍使用该插件，会被拒绝连接（`Access denied` / `plugin cannot be loaded`）。改用 `caching_sha2_password`：

   ```sql
   ALTER USER 'incident_app'@'%' IDENTIFIED WITH caching_sha2_password BY '你的口令';
   FLUSH PRIVILEGES;
   ```

   ```powershell
   # 排查当前账号用的是哪种插件（输出含 mysql_native_password 即为需要改）
   mysql -uroot -p -e "select user,host,plugin from mysql.user where user='incident_app';"
   ```

2. **`caching_sha2_password` 走非 SSL 连接时**，JDBC URL 必须带 `allowPublicKeyRetrieval=true`（`.env.example` 与 README 示例均已包含），否则报 `Public Key Retrieval is not allowed`。
3. **`mysql_upgrade` 已移除**（8.0.16 起弃用），原地升级由 `mysqld` 启动时自动完成，无需再执行该命令。
4. `seed.sql` 使用的 `ON DUPLICATE KEY UPDATE ... VALUES(col)` 在 8.4 仍受支持（自 8.0.20 起标记 deprecated，只提示不影响执行）；`utf8mb4_0900_ai_ci` 与 `DATETIME(6)` 在 8.4 行为不变。
5. **8.0 → 8.4 的数据目录升级不可逆。** `mysqld` 首次以 8.4 启动旧数据目录时会自动升级数据字典，之后**不能再回退到 8.0 二进制**（会拒绝启动）。升级前务必 `mysqldump` 或文件级备份；服务名可沿用（如 `MySQL80`）但实际二进制已是 8.4，此时 `net stop MySQL80` 仍有效。

### 多人开发的数据库约定

**数据库各自本地独立，不共享同一实例。** 这不是网络限制问题，而是流程要求：验收标准要求「从空库执行 `schema.sql` 与 `seed.sql` 初始化」，共享库会导致数据互相覆盖、统计复算样本被污染、并发用例（QA-06）偶发失败。

- 每名成员按上面「快速开始」在本机建库。`schema.sql` 与幂等的 `seed.sql` 保证各人初始数据完全一致。
- 部署服务器上的库（含 `192.168.2.4`）仅用于部署验证与答辩演示，不对团队开放日常开发。
- 确需临时共享时，走 Tailscale 组网访问私网地址，并为**每名成员单独建账号**：禁止共用 `root`，禁止授予 `DROP`。
- 连接不同实例只需覆盖 `DB_URL` 环境变量；代码与文档默认值（`127.0.0.1:3306`）无需改动。

已知边界（阶段一）：认证拦截器目前仅校验 JWT 签名与有效期，**尚未回查账号状态与 `token_version`**；因此"停用账号即时生效""改密后旧令牌失效"与首个管理员引导等能力随阶段二交付，验收用例 QA-04/QA-05 在阶段一不适用。
