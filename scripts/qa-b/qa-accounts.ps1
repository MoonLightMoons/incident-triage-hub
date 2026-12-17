# 系统验收脚本（QA-01 ~ QA-06：健康、账号、用户管理、最后管理员）
. "$PSScriptRoot\qa-env.ps1"

$results = [System.Collections.Generic.List[object]]::new()
$script:TestUserId = $null
$script:TestUsername = $null
$script:Aligned = $false

function Check($id, $desc, $ok, $actual) {
    $state = if ($ok) { 'PASS' } else { 'FAIL' }
    $results.Add([pscustomobject]@{ 用例 = $id; 结论 = $state; 检查点 = $desc; 实测 = "$actual" })
    $color = if ($ok) { 'Green' } else { 'Red' }
    Write-Host ("  [{0}] {1}  {2}" -f $state, $id, $desc) -ForegroundColor $color
    if (-not $ok) { Write-Host ("        实测: " + $actual) -ForegroundColor Yellow }
}

function Clear-AccountData {
    # 一致性校验未通过时，库里的同 ID 记录可能属于别的库，禁止按 HTTP 返回的 ID 删除
    if (-not $script:Aligned) {
        Write-Host "  [跳过清理] 应用与数据库一致性未通过，禁止按 HTTP 返回 ID 删库" -ForegroundColor Yellow
        return
    }
    if ($script:TestUserId -and $script:TestUsername) {
        SqlSafe "DELETE FROM sys_admin_audit_log WHERE target_type='USER' AND target_id=$($script:TestUserId);" | Out-Null
        # ID 与本轮完整用户名同时匹配才删除
        SqlSafe "DELETE FROM sys_user WHERE id=$($script:TestUserId) AND username='$($script:TestUsername)';" | Out-Null
        Write-Host ("  已清理测试账号 #$($script:TestUserId)") -ForegroundColor DarkGray
    }
    Clear-TestData
    if ($m1) { Restore-AdminStatus $m1 }
}

trap {
    Write-Host "`n[异常] $($_.Exception.Message)" -ForegroundColor Red
    Clear-AccountData
    exit 1
}

# 先完成身份与"应用—数据库同库"校验，之后才允许任何写操作
$r1 = Login 'r1'; $a1 = Login 'a1'; $m1 = Login 'm1'
Assert-AppDbAligned $m1
$script:Aligned = $true

Write-Host "=== QA-01 健康检查 ===" -ForegroundColor Cyan
$h = Call 'GET' '/api/health' $null $null
Check 'QA-01' '数据库正常时返回 200/UP' ($h.Http -eq '200' -and $h.Data.status -eq 'UP') "http=$($h.Http) status=$($h.Data.status)"
Check 'QA-01' '响应不含地址、凭据或堆栈' (-not ($h.Raw -match 'jdbc:|password|Exception|at com\.')) $h.Raw

Write-Host "`n=== QA-02 注册 ===" -ForegroundColor Cyan
$script:TestUsername = "${RunId}_u"
$reg = Call 'POST' '/api/auth/register' $null @{ username = $script:TestUsername; password = 'Qa#Pass2026'; realName = '验收测试用户' }
Check 'QA-02' '注册成功且角色为 REPORTER' ($reg.Code -eq 200 -and $reg.Data.role -eq 'REPORTER') "code=$($reg.Code) role=$($reg.Data.role)"
$script:TestUserId = [long]$reg.Data.id
Check 'QA-02' '响应体不含密码或摘要字段' (-not ($reg.Raw -match 'password|hash|\$2[aby]\$')) '无敏感字段'
$dup = Call 'POST' '/api/auth/register' $null @{ username = $script:TestUsername; password = 'Qa#Pass2026'; realName = '重复' }
Check 'QA-02' '重复用户名返回 40904' ($dup.Code -eq 40904) "code=$($dup.Code)"
$extra = Call 'POST' '/api/auth/register' $null @{ username = "$script:TestUsername-x"; password = 'Qa#Pass2026'; realName = '越权'; role = 'ADMIN' }
Check 'QA-02' '额外 role 字段返回 40001' ($extra.Code -eq 40001) "code=$($extra.Code)"

Write-Host "`n=== QA-03 登录与令牌 ===" -ForegroundColor Cyan
Check 'QA-03' '合法账号可登录并取得令牌' ($null -ne $r1 -and $r1.Length -gt 50) "token_len=$($r1.Length)"
Check 'QA-03' '密码错误返回 40101' ((Call 'POST' '/api/auth/login' $null @{ username = 'r1'; password = 'wrong' }).Code -eq 40101) '40101'
Check 'QA-03' '缺少令牌返回 40101' ((Call 'GET' '/api/auth/profile' $null $null).Code -eq 40101) '40101'
Check 'QA-03' '无效令牌返回 40101' ((Call 'GET' '/api/auth/profile' 'not-a-jwt' $null).Code -eq 40101) '40101'
$prof = Call 'GET' '/api/auth/profile' $r1 $null
Check 'QA-03' '查询本人资料成功' ($prof.Code -eq 200 -and $prof.Data.username -eq 'r1') "user=$($prof.Data.username)"

Write-Host "`n=== QA-04 修改密码 ===" -ForegroundColor Cyan
Check 'QA-04' '旧密码错误返回 40001' ((Call 'PUT' '/api/auth/password' $r1 @{ oldPassword = 'wrong'; newPassword = 'Qa#New2026' }).Code -eq 40001) '40001'
$okPwd = Call 'PUT' '/api/auth/password' $r1 @{ oldPassword = 'Passw0rd!2026'; newPassword = 'Qa#New2026' }
Check 'QA-04' '合法改密成功' ($okPwd.Code -eq 200) "code=$($okPwd.Code)"
Check 'QA-04' '改密后旧令牌失效（40101）' ((Call 'GET' '/api/auth/profile' $r1 $null).Code -eq 40101) '40101'
Check 'QA-04' '改密后旧密码不可登录' ((Call 'POST' '/api/auth/login' $null @{ username = 'r1'; password = 'Passw0rd!2026' }).Code -eq 40101) '40101'
$r1 = Login 'r1' 'Qa#New2026'
Check 'QA-04' '新密码可登录' ($null -ne $r1) "token=$([bool]$r1)"
$null = Call 'PUT' '/api/auth/password' $r1 @{ oldPassword = 'Qa#New2026'; newPassword = 'Passw0rd!2026' }
$r1 = Login 'r1'
Check 'QA-04' '已还原演示口令' ($null -ne $r1) 'restored'

Write-Host "`n=== QA-05 用户管理与审计 ===" -ForegroundColor Cyan
$users = Call 'GET' '/api/users?page=1&size=10' $m1 $null
Check 'QA-05' '管理员可分页查询用户' ($users.Code -eq 200 -and $users.Data.total -ge 6) "total=$($users.Data.total)"
Check 'QA-05' '非管理员查询用户返回 40301' ((Call 'GET' '/api/users' $r1 $null).Code -eq 40301) '40301'
$role = Call 'PUT' "/api/users/$($script:TestUserId)/role" $m1 @{ role = 'ANALYST' }
Check 'QA-05' '修改角色成功' ($role.Code -eq 200 -and $role.Data.role -eq 'ANALYST') "role=$($role.Data.role)"
$disable = Call 'PUT' "/api/users/$($script:TestUserId)/status" $m1 @{ status = 0 }
Check 'QA-05' '停用账号成功' ($disable.Code -eq 200 -and $disable.Data.status -eq 0) "status=$($disable.Data.status)"
Check 'QA-05' '停用后无法登录（40101）' ((Call 'POST' '/api/auth/login' $null @{ username = $script:TestUsername; password = 'Qa#Pass2026' }).Code -eq 40101) '40101'
Check 'QA-05' '重新启用成功' ((Call 'PUT' "/api/users/$($script:TestUserId)/status" $m1 @{ status = 1 }).Code -eq 200) '200'
$auditRows = Sql "SELECT COUNT(*) FROM sys_admin_audit_log WHERE target_type='USER' AND target_id=$($script:TestUserId);"
Check 'QA-05' '每次变更写入审计（限定目标类型与本次 ID）' ([int]$auditRows -ge 2) "audit_rows=$auditRows"

Write-Host "`n=== QA-06 最后管理员保护 ===" -ForegroundColor Cyan
# 通过用户名解析 ID，不使用固定主键
$m1Id = [long](Sql "SELECT id FROM sys_user WHERE username='m1';")
$m2Id = [long](Sql "SELECT id FROM sys_user WHERE username='m2';")
Snapshot-AdminStatus 'm1'; Snapshot-AdminStatus 'm2'
Check 'QA-06' '停用一名管理员（仍剩一名）成功' ((Call 'PUT' "/api/users/$m2Id/status" $m1 @{ status = 0 }).Code -eq 200) "m2=$m2Id"
Check 'QA-06' '停用最后一名启用管理员返回 40905' ((Call 'PUT' "/api/users/$m1Id/status" $m1 @{ status = 0 }).Code -eq 40905) '40905'
Check 'QA-06' '降级最后一名管理员返回 40905' ((Call 'PUT' "/api/users/$m1Id/role" $m1 @{ role = 'REPORTER' }).Code -eq 40905) '40905'
$null = Call 'PUT' "/api/users/$m2Id/status" $m1 @{ status = 1 }
$adminCount = Sql "SELECT COUNT(*) FROM sys_user WHERE role='ADMIN' AND status=1;"
Check 'QA-06' '恢复后仍有两名启用管理员' ([int]$adminCount -eq 2) "admins=$adminCount"

Clear-AccountData
$pass = ($results | Where-Object { $_.结论 -eq 'PASS' }).Count
$fail = ($results | Where-Object { $_.结论 -eq 'FAIL' }).Count
Write-Host "`n=== 结果汇总 ===" -ForegroundColor Cyan
$results | Where-Object { $_.结论 -eq 'FAIL' } | Format-Table -AutoSize | Out-String | Write-Host
Write-Host ("通过 $pass / 失败 $fail / 合计 " + $results.Count)
if ($fail -gt 0) { exit 1 }
