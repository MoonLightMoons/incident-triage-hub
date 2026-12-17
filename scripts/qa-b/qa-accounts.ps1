# 系统验收脚本（QA-01 ~ QA-09：账号与主数据）
# 用法：pwsh -File qa-accounts.ps1
$ErrorActionPreference = 'Continue'
$base = 'http://localhost:9001'
$utf8 = New-Object Text.UTF8Encoding($false)
$results = [System.Collections.Generic.List[object]]::new()

function Call($method, $path, $token, $obj) {
    $out = Join-Path $env:TEMP 'qa-body.json'
    if (Test-Path $out) { Remove-Item $out -Force }
    $cargs = @('-s', '-o', $out, '-w', '%{http_code}', '-X', $method, '-H', 'Accept: application/json')
    if ($token) { $cargs += @('-H', "Authorization: Bearer $token") }
    if ($null -ne $obj) {
        $tmp = Join-Path $env:TEMP 'qa-req.json'
        [IO.File]::WriteAllText($tmp, ($obj | ConvertTo-Json -Compress -Depth 6), $utf8)
        $cargs += @('-H', 'Content-Type: application/json; charset=utf-8', '--data-binary', "@$tmp")
    }
    $cargs += "$base$path"
    $http = (& curl.exe @cargs | Out-String).Trim()
    $body = ''
    if (Test-Path $out) { $body = [IO.File]::ReadAllText($out) }
    $j = $null; try { $j = $body | ConvertFrom-Json } catch { }
    return [pscustomobject]@{ Http = $http; Code = $j.code; Msg = $j.message; Data = $j.data; Raw = $body }
}

function Check($id, $desc, $ok, $actual) {
    $state = if ($ok) { 'PASS' } else { 'FAIL' }
    $results.Add([pscustomobject]@{ 用例 = $id; 结论 = $state; 检查点 = $desc; 实测 = $actual })
    $color = if ($ok) { 'Green' } else { 'Red' }
    Write-Host ("  [{0}] {1}  {2}" -f $state, $id, $desc) -ForegroundColor $color
    if (-not $ok) { Write-Host ("        实测: " + $actual) -ForegroundColor Yellow }
}

function Login($user, $pwd = 'Passw0rd!2026') {
    $r = Call 'POST' '/api/auth/login' $null @{ username = $user; password = $pwd }
    if ($r.Code -eq 200) { return $r.Data.accessToken }
    return $null
}

Write-Host "=== QA-01 健康检查 ===" -ForegroundColor Cyan
$h = Call 'GET' '/api/health' $null $null
Check 'QA-01' '数据库正常时返回 200/UP' ($h.Http -eq '200' -and $h.Data.status -eq 'UP') "http=$($h.Http) status=$($h.Data.status)"
$leak = $h.Raw -match 'jdbc:|password|Exception|at com\.'
Check 'QA-01' '响应不含地址、凭据或堆栈' (-not $leak) $h.Raw

Write-Host "`n=== QA-02 注册 ===" -ForegroundColor Cyan
$uname = 'qa_r_' + (Get-Date -Format 'HHmmss')
$reg = Call 'POST' '/api/auth/register' $null @{ username = $uname; password = 'Qa#Pass2026'; realName = '验收测试用户' }
Check 'QA-02' '注册成功且角色为 REPORTER' ($reg.Code -eq 200 -and $reg.Data.role -eq 'REPORTER') "code=$($reg.Code) role=$($reg.Data.role)"
Check 'QA-02' '响应体不含密码或摘要字段' (-not ($reg.Raw -match 'password|hash|\$2[aby]\$')) $reg.Raw
$dup = Call 'POST' '/api/auth/register' $null @{ username = $uname; password = 'Qa#Pass2026'; realName = '重复' }
Check 'QA-02' '重复用户名返回 40904' ($dup.Code -eq 40904) "code=$($dup.Code)"
$extra = Call 'POST' '/api/auth/register' $null @{ username = $uname + 'x'; password = 'Qa#Pass2026'; realName = '越权'; role = 'ADMIN' }
Check 'QA-02' '额外 role 字段返回 40001' ($extra.Code -eq 40001) "code=$($extra.Code) msg=$($extra.Msg)"

Write-Host "`n=== QA-03 登录与令牌 ===" -ForegroundColor Cyan
$r1 = Login 'r1'; $a1 = Login 'a1'; $m1 = Login 'm1'; $a2 = Login 'a2'; $r2 = Login 'r2'; $m2 = Login 'm2'
Check 'QA-03' '合法账号可登录并取得令牌' ($null -ne $r1 -and $r1.Length -gt 50) "token length=$($r1.Length)"
$bad = Call 'POST' '/api/auth/login' $null @{ username = 'r1'; password = 'wrong' }
Check 'QA-03' '密码错误返回 40101' ($bad.Code -eq 40101) "code=$($bad.Code)"
$noTok = Call 'GET' '/api/auth/profile' $null $null
Check 'QA-03' '缺少令牌返回 40101' ($noTok.Code -eq 40101) "code=$($noTok.Code) http=$($noTok.Http)"
$badTok = Call 'GET' '/api/auth/profile' 'not-a-jwt' $null
Check 'QA-03' '无效令牌返回 40101' ($badTok.Code -eq 40101) "code=$($badTok.Code)"
$prof = Call 'GET' '/api/auth/profile' $r1 $null
Check 'QA-03' '查询本人资料成功' ($prof.Code -eq 200 -and $prof.Data.username -eq 'r1') "code=$($prof.Code) user=$($prof.Data.username)"

Write-Host "`n=== QA-04 修改密码 ===" -ForegroundColor Cyan
$newPwd = 'Qa#New2026'
$badOld = Call 'PUT' '/api/auth/password' $r1 @{ oldPassword = 'totally-wrong'; newPassword = $newPwd }
Check 'QA-04' '旧密码错误返回 40001' ($badOld.Code -eq 40001) "code=$($badOld.Code)"
$okPwd = Call 'PUT' '/api/auth/password' $r1 @{ oldPassword = 'Passw0rd!2026'; newPassword = $newPwd }
Check 'QA-04' '合法改密成功' ($okPwd.Code -eq 200) "code=$($okPwd.Code) msg=$($okPwd.Msg)"
$oldTok = Call 'GET' '/api/auth/profile' $r1 $null
Check 'QA-04' '改密后旧令牌失效（40101）' ($oldTok.Code -eq 40101) "code=$($oldTok.Code)"
$oldLogin = Call 'POST' '/api/auth/login' $null @{ username = 'r1'; password = 'Passw0rd!2026' }
Check 'QA-04' '改密后旧密码不可登录' ($oldLogin.Code -eq 40101) "code=$($oldLogin.Code)"
$r1 = Login 'r1' $newPwd
Check 'QA-04' '新密码可登录' ($null -ne $r1) "token=$([bool]$r1)"
# 还原口令，避免影响后续用例与文档口径
$null = Call 'PUT' '/api/auth/password' $r1 @{ oldPassword = $newPwd; newPassword = 'Passw0rd!2026' }
$r1 = Login 'r1'

Write-Host "`n=== QA-05 用户管理与审计 ===" -ForegroundColor Cyan
$users = Call 'GET' '/api/users?page=1&size=10' $m1 $null
Check 'QA-05' '管理员可分页查询用户' ($users.Code -eq 200 -and $users.Data.total -ge 6) "code=$($users.Code) total=$($users.Data.total)"
$nonAdminUsers = Call 'GET' '/api/users' $r1 $null
Check 'QA-05' '非管理员查询用户返回 40301' ($nonAdminUsers.Code -eq 40301) "code=$($nonAdminUsers.Code)"
# 把测试用户改为 ANALYST，再改回 REPORTER
$target = ($users.Data.items | Where-Object { $_.username -eq $uname })
$role = Call 'PUT' "/api/users/$($target.id)/role" $m1 @{ role = 'ANALYST' }
Check 'QA-05' '修改角色成功' ($role.Code -eq 200 -and $role.Data.role -eq 'ANALYST') "code=$($role.Code) role=$($role.Data.role)"
$disable = Call 'PUT' "/api/users/$($target.id)/status" $m1 @{ status = 0 }
Check 'QA-05' '停用账号成功' ($disable.Code -eq 200 -and $disable.Data.status -eq 0) "code=$($disable.Code) status=$($disable.Data.status)"
$disabledLogin = Call 'POST' '/api/auth/login' $null @{ username = $uname; password = 'Qa#Pass2026' }
Check 'QA-05' '停用后无法登录（40101）' ($disabledLogin.Code -eq 40101) "code=$($disabledLogin.Code)"
$reEnable = Call 'PUT' "/api/users/$($target.id)/status" $m1 @{ status = 1 }
Check 'QA-05' '重新启用成功' ($reenable.Code -eq 200 -and $reEnable.Data.status -eq 1) "code=$($reEnable.Code)"

Write-Host "`n=== QA-06 最后管理员保护 ===" -ForegroundColor Cyan
$dis2 = Call 'PUT' '/api/users/6/status' $m1 @{ status = 0 }
Check 'QA-06' '停用一名管理员（仍剩一名）成功' ($dis2.Code -eq 200) "code=$($dis2.Code) msg=$($dis2.Msg)"
$dis1 = Call 'PUT' '/api/users/5/status' $m1 @{ status = 0 }
Check 'QA-06' '停用最后一名启用管理员返回 40905' ($dis1.Code -eq 40905) "code=$($dis1.Code) msg=$($dis1.Msg)"
$down = Call 'PUT' '/api/users/5/role' $m1 @{ role = 'REPORTER' }
Check 'QA-06' '降级最后一名管理员返回 40905' ($down.Code -eq 40905) "code=$($down.Code) msg=$($down.Msg)"
$null = Call 'PUT' '/api/users/6/status' $m1 @{ status = 1 }
Check 'QA-06' '恢复第二名管理员' ((Call 'GET' '/api/users?role=ADMIN' $m1 $null).Data.total -ge 2) 'restored'

Write-Host "`n=== 结果汇总 ===" -ForegroundColor Cyan
$results | Format-Table -AutoSize | Out-String | Write-Host
$pass = ($results | Where-Object { $_.结论 -eq 'PASS' }).Count
$fail = ($results | Where-Object { $_.结论 -eq 'FAIL' }).Count
Write-Host ("通过 $pass / 失败 $fail / 合计 " + $results.Count)
if ($fail -gt 0) { exit 1 }

