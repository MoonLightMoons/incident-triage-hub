# 验收脚本公共环境（成员 B）
#
# 目标（对应评审意见）：让"应用"与"SQL 核对"指向同一个数据库，且所有测试数据都能可靠清理。
#
# 用法：
#   . "$PSScriptRoot\qa-env.ps1"          # 引入
#   Assert-AppDbAligned $token             # 执行前探针校验，不一致直接中止
#   $id = New-TestIncident $token @{...}   # 创建工单并登记，便于 finally 清理
#   Clear-TestData                         # 清理（可用 trap/finally 调用）
#
# 环境变量：
#   QA_DB         目标数据库（默认 incident_triage_dev）
#   QA_BASE_URL   被测应用地址（默认 http://localhost:9001）
#   QA_ALLOW_DEV  目标为开发库时必须显式设为 1，否则脚本拒绝执行
#   QA_MYSQL_EXE  可选，mysql.exe 完整路径，默认从 PATH 查找
#   QA_MYSQL_USER / QA_MYSQL_PASSWORD  数据库账号（默认 incident_app / Incident#2026）

$ErrorActionPreference = 'Continue'

# 全小写且只用 [a-z0-9_]：契约规定用户名匹配 [a-z0-9_]{3,32}，连字符会导致注册被拒
$RunId = 'qarun_' + (Get-Date -Format 'yyMMddHHmmss')
$Db = if ($env:QA_DB) { $env:QA_DB } else { 'incident_triage_dev' }
$BaseUrl = if ($env:QA_BASE_URL) { $env:QA_BASE_URL } else { 'http://localhost:9001' }
$mysql = if ($env:QA_MYSQL_EXE) { $env:QA_MYSQL_EXE } else { 'mysql.exe' }
$mysqlUser = if ($env:QA_MYSQL_USER) { $env:QA_MYSQL_USER } else { 'incident_app' }
$env:MYSQL_PWD = if ($env:QA_MYSQL_PASSWORD) { $env:QA_MYSQL_PASSWORD } else { 'Incident#2026' }
$utf8 = New-Object Text.UTF8Encoding($false)

if ($Db -eq 'incident_triage_dev' -and $env:QA_ALLOW_DEV -ne '1') {
    Write-Host "[拒绝执行] 目标库为开发库 $Db。" -ForegroundColor Red
    Write-Host "           请设置 QA_DB 指向独立验收库；确需在开发库上运行时请显式设置 QA_ALLOW_DEV=1。" -ForegroundColor Red
    exit 2
}

$mysql = (Get-Command -Name $mysql -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source

$script:CreatedIncidentIds = [System.Collections.Generic.List[long]]::new()
$script:AdminStatusSnapshot = @{}

function Sql($q) {
    # 注意：必须写成 "-u$mysqlUser"，否则 PowerShell 会把 -u$mysqlUser 当字面量传给 mysql，
    # 导致认证失败并静默返回空结果（会被误判成"应用与数据库不一致"）。
    $rows = & $mysql "-u$mysqlUser" "-N" "-B" "--default-character-set=utf8mb4" $Db "-e" $q 2>&1
    $code = $LASTEXITCODE
    $text = (($rows | Where-Object { $_ -notmatch '^mysql: \[Warning\]' }) | Out-String).Trim()
    if ($code -ne 0) {
        # 必须显式抛出：静默返回空串会让"连接/认证失败"伪装成"查询结果为空"
        throw "SQL 执行失败（mysql exit=$code）：$text`n  语句：$q"
    }
    return $text
}

# 清理路径专用：失败只告警、不抛出，避免清理过程中的异常掩盖真正的失败原因
function SqlSafe($q) {
    try { return (Sql $q) } catch {
        Write-Host ("  [SQL 警告] " + ($_.Exception.Message -split "`n")[0]) -ForegroundColor Yellow
        return $null
    }
}

function Call($method, $path, $token, $obj) {
    $out = Join-Path $env:TEMP "qa-body-$RunId.json"
    if (Test-Path $out) { Remove-Item $out -Force }
    $cargs = @('-s', '-o', $out, '-w', '%{http_code}', '-X', $method, '-H', 'Accept: application/json')
    if ($token) { $cargs += @('-H', "Authorization: Bearer $token") }
    if ($null -ne $obj) {
        $tmp = Join-Path $env:TEMP "qa-req-$RunId.json"
        [IO.File]::WriteAllText($tmp, ($obj | ConvertTo-Json -Compress -Depth 6), $utf8)
        $cargs += @('-H', 'Content-Type: application/json; charset=utf-8', '--data-binary', "@$tmp")
    }
    $cargs += "$BaseUrl$path"
    $http = (& curl.exe @cargs | Out-String).Trim()
    $body = ''
    if (Test-Path $out) { $body = [IO.File]::ReadAllText($out) }
    $j = $null; try { $j = $body | ConvertFrom-Json } catch { }
    return [pscustomobject]@{ Http = $http; Code = $j.code; Msg = $j.message; Data = $j.data; Raw = $body }
}

function Login($username, $password = 'Passw0rd!2026') {
    $r = Call 'POST' '/api/auth/login' $null @{ username = $username; password = $password }
    if ($r.Code -eq 200) { return $r.Data.accessToken } else { return $null }
}

function NowUtc { return [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ') }

# 应用与数据库一致性探针：**只读**，不创建任何数据。
# 做法：用管理员令牌通过 API 读取 m1 的 id，再回库核对这个 id 对应的用户名。
# 不一致说明 QA_DB 与应用实际连接的库不是同一个，此时任何"按 HTTP 返回 ID 删数据"都可能误伤。
function Assert-AppDbAligned($adminToken) {
    $r = Call 'GET' '/api/users?username=m1' $adminToken $null
    if ($r.Code -ne 200 -or -not $r.Data.items -or @($r.Data.items).Count -eq 0) {
        throw "探针失败：无法通过 API 读取 m1 账号（code=$($r.Code)），应用可能不可用"
    }
    $appId = [long]@($r.Data.items)[0].id
    $nameInDb = Sql "SELECT username FROM sys_user WHERE id=$appId;"
    if ($nameInDb -ne 'm1') {
        throw "应用与数据库不一致：API 返回 m1 的 id=$appId，但库 $Db 中该 id 对应 '$nameInDb'。请让应用与 QA_DB 指向同一数据库后重试。"
    }
    Write-Host ("  [探针] 应用与数据库 $Db 一致（m1 的 id=$appId 已双向核对，未写入任何数据）") -ForegroundColor DarkGray
}

function New-TestIncident($token, $title, $assetId = 1) {
    $full = "$RunId $title"
    $r = Call 'POST' '/api/incidents' $token @{ title = $full; description = '验收脚本数据'; assetId = $assetId; occurredAt = (NowUtc) }
    if ($r.Code -eq 200) { $script:CreatedIncidentIds.Add([long]$r.Data.id) }
    return $r
}

function Register-Incident($id) {
    if ($id) { $script:CreatedIncidentIds.Add([long]$id) }
}

function Remove-IncidentRow($id) {
    SqlSafe "DELETE FROM biz_incident_action WHERE incident_id=$id;" | Out-Null
    SqlSafe "DELETE FROM biz_ai_assessment WHERE incident_id=$id;" | Out-Null
    SqlSafe "DELETE FROM biz_incident_status_log WHERE incident_id=$id;" | Out-Null
    SqlSafe "DELETE FROM biz_incident WHERE id=$id;" | Out-Null
}

# 只清理本轮创建的数据，并逐条核对归属（标题必须带本轮标识）。
function Clear-TestData {
    $removed = 0
    foreach ($id in @($script:CreatedIncidentIds)) {
        $title = SqlSafe "SELECT title FROM biz_incident WHERE id=$id;"
        if ([string]::IsNullOrWhiteSpace($title)) { continue }
        if ($title.StartsWith($RunId)) {
            Remove-IncidentRow $id
            $removed++
        } else {
            Write-Host ("  [跳过] 工单 #$id 不属于本轮（标题：$title）") -ForegroundColor Yellow
        }
    }
    if ($removed -gt 0) { Write-Host ("  已清理 $removed 张本轮测试工单") -ForegroundColor DarkGray }
    $script:CreatedIncidentIds.Clear()
}

# 记录并恢复管理员启用状态，避免脚本在中途失败后把账号留在停用状态。
function Snapshot-AdminStatus($username) {
    $row = Sql "SELECT CONCAT(id,':',status) FROM sys_user WHERE username='$username';"
    if ($row) { $script:AdminStatusSnapshot[$username] = $row }
}

function Restore-AdminStatus($token) {
    foreach ($name in $script:AdminStatusSnapshot.Keys) {
        $parts = $script:AdminStatusSnapshot[$name] -split ':'
        $id = [long]$parts[0]; $status = [int]$parts[1]
        $null = Call 'PUT' "/api/users/$id/status" $token @{ status = $status }
    }
    $script:AdminStatusSnapshot.Clear()
}
