# 系统验收脚本（QA-07 ~ QA-09：资产、分级规则、停用资产）
$ErrorActionPreference = 'Continue'
$base = 'http://localhost:9001'
$utf8 = New-Object Text.UTF8Encoding($false)
$results = [System.Collections.Generic.List[object]]::new()
$mysql = 'D:\MySQL\mysql-8.4.13-winx64\bin\mysql.exe'
$env:MYSQL_PWD = 'Incident#2026'
# 数据库隔离：默认使用 dev 库，可通过 QA_DB 指向独立验收库；
# 指向 dev 库时必须显式设置 QA_ALLOW_DEV=1，避免误改开发数据。
$Db = if ($env:QA_DB) { $env:QA_DB } else { 'incident_triage_dev' }
if ($Db -eq 'incident_triage_dev' -and $env:QA_ALLOW_DEV -ne '1') {
    Write-Host "[拒绝执行] 当前指向开发库 $Db。请设置 QA_DB 指向独立验收库，或显式设置 QA_ALLOW_DEV=1。" -ForegroundColor Red
    exit 2
}

function Call($method, $path, $token, $obj) {
    $out = Join-Path $env:TEMP 'qa2-body.json'
    if (Test-Path $out) { Remove-Item $out -Force }
    $cargs = @('-s', '-o', $out, '-w', '%{http_code}', '-X', $method, '-H', 'Accept: application/json')
    if ($token) { $cargs += @('-H', "Authorization: Bearer $token") }
    if ($null -ne $obj) {
        $tmp = Join-Path $env:TEMP 'qa2-req.json'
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
    $results.Add([pscustomobject]@{ 用例 = $id; 结论 = $state; 检查点 = $desc; 实测 = "$actual" })
    $color = if ($ok) { 'Green' } else { 'Red' }
    Write-Host ("  [{0}] {1}  {2}" -f $state, $id, $desc) -ForegroundColor $color
    if (-not $ok) { Write-Host ("        实测: " + $actual) -ForegroundColor Yellow }
}
function Login($u, $p = 'Passw0rd!2026') {
    $r = Call 'POST' '/api/auth/login' $null @{ username = $u; password = $p }
    if ($r.Code -eq 200) { return $r.Data.accessToken } else { return $null }
}
function Sql($q) {
    $rows = & $mysql -uincident_app -N -B $Db -e $q 2>$null
    return ($rows | Out-String).Trim()
}

$m1 = Login 'm1'; $r1 = Login 'r1'; $a1 = Login 'a1'
$code = 'QA-AS-' + (Get-Date -Format 'HHmmss')

Write-Host "=== QA-07 资产管理 ===" -ForegroundColor Cyan
$create = Call 'POST' '/api/assets' $m1 @{ assetCode = $code; assetName = '验收测试资产'; category = '测试'; criticality = 3; slaResponseMin = 30 }
Check 'QA-07' '管理员新增资产成功' ($create.Code -eq 200 -and $create.Data.assetCode -eq $code) "code=$($create.Code) id=$($create.Data.id)"
$assetId = $create.Data.id
$dupCode = Call 'POST' '/api/assets' $m1 @{ assetCode = $code; assetName = '重复编码'; category = '测试'; criticality = 3; slaResponseMin = 30 }
Check 'QA-07' '重复资产编码返回 40904' ($dupCode.Code -eq 40904) "code=$($dupCode.Code)"
$nonAdmin = Call 'POST' '/api/assets' $r1 @{ assetCode = $code + 'X'; assetName = '越权'; category = '测试'; criticality = 3; slaResponseMin = 30 }
Check 'QA-07' '非管理员新增资产返回 40301' ($nonAdmin.Code -eq 40301) "code=$($nonAdmin.Code)"
$update = Call 'PUT' "/api/assets/$assetId" $m1 @{ assetName = '验收测试资产（改名）'; criticality = 4 }
Check 'QA-07' '修改资产成功' ($update.Code -eq 200 -and $update.Data.criticality -eq 4) "code=$($update.Code) criticality=$($update.Data.criticality)"
$disable = Call 'PUT' "/api/assets/$assetId" $m1 @{ status = 0 }
Check 'QA-07' '停用资产成功' ($disable.Code -eq 200 -and $disable.Data.status -eq 0) "code=$($disable.Code)"
$listR = Call 'GET' '/api/assets?page=1&size=50' $r1 $null
$hidden = -not ($listR.Data.items | Where-Object { $_.id -eq $assetId })
Check 'QA-07' '普通用户目录中隐藏停用资产' ($listR.Code -eq 200 -and $hidden) "code=$($listR.Code) 隐藏=$hidden"
$byId = Call 'GET' "/api/assets/$assetId" $r1 $null
Check 'QA-07' '普通用户按 ID 查停用资产返回 40401' ($byId.Code -eq 40401) "code=$($byId.Code)"
$audit = Sql "SELECT COUNT(*) FROM sys_admin_audit_log WHERE target_type='ASSET' AND target_id=$assetId;"
Check 'QA-07' '资产变更写入管理审计' ([int]$audit -ge 2) "audit_rows=$audit"

Write-Host "`n=== QA-08 分级规则 ===" -ForegroundColor Cyan
$rules = Call 'GET' '/api/severity-rules' $m1 $null
Check 'QA-08' '可查询四档规则' ($rules.Code -eq 200 -and $rules.Data.Count -eq 4) "code=$($rules.Code) count=$($rules.Data.Count)"
$before = ($rules.Data | ForEach-Object { "$($_.severityCode):$($_.scoreMin)-$($_.scoreMax)" }) -join ','
$first = $rules.Data[0]
$single = Call 'PUT' "/api/severity-rules/$($first.id)" $m1 @{ slaResolveHours = $first.slaResolveHours }
Check 'QA-08' '修改单档说明成功' ($single.Code -eq 200) "code=$($single.Code) msg=$($single.Msg)"
# 缺档：只给三档
$badBands = @(
    @{ severityCode = 'P0'; scoreMin = 85; scoreMax = 100 },
    @{ severityCode = 'P1'; scoreMin = 65; scoreMax = 84 },
    @{ severityCode = 'P2'; scoreMin = 40; scoreMax = 64 }
)
$missing = Call 'PUT' "/api/severity-rules/$($first.id)" $m1 @{ scoreBands = $badBands }
Check 'QA-08' '缺档的四档区间返回 40001' ($missing.Code -eq 40001) "code=$($missing.Code) msg=$($missing.Msg)"
$afterBad = Sql "SELECT GROUP_CONCAT(CONCAT(severity_code,':',score_min,'-',score_max) ORDER BY severity_code) FROM biz_severity_rule;"
Check 'QA-08' '非法提交未产生部分更新' ($afterBad -eq 'P0:85-100,P1:65-84,P2:40-64,P3:0-39') "after=$afterBad"
# 断档：P2 上限 63
$gapBands = @(
    @{ severityCode = 'P0'; scoreMin = 85; scoreMax = 100 },
    @{ severityCode = 'P1'; scoreMin = 65; scoreMax = 84 },
    @{ severityCode = 'P2'; scoreMin = 40; scoreMax = 63 },
    @{ severityCode = 'P3'; scoreMin = 0; scoreMax = 39 }
)
$gap = Call 'PUT' "/api/severity-rules/$($first.id)" $m1 @{ scoreBands = $gapBands }
Check 'QA-08' '断档区间返回 40001' ($gap.Code -eq 40001) "code=$($gap.Code) msg=$($gap.Msg)"
# 重叠：P1 下限 60
$overlapBands = @(
    @{ severityCode = 'P0'; scoreMin = 85; scoreMax = 100 },
    @{ severityCode = 'P1'; scoreMin = 60; scoreMax = 84 },
    @{ severityCode = 'P2'; scoreMin = 40; scoreMax = 64 },
    @{ severityCode = 'P3'; scoreMin = 0; scoreMax = 39 }
)
$overlap = Call 'PUT' "/api/severity-rules/$($first.id)" $m1 @{ scoreBands = $overlapBands }
Check 'QA-08' '重叠区间返回 40001' ($overlap.Code -eq 40001) "code=$($overlap.Code) msg=$($overlap.Msg)"
# 合法调整：整体下移
$legalBands = @(
    @{ severityCode = 'P0'; scoreMin = 86; scoreMax = 100 },
    @{ severityCode = 'P1'; scoreMin = 66; scoreMax = 85 },
    @{ severityCode = 'P2'; scoreMin = 41; scoreMax = 65 },
    @{ severityCode = 'P3'; scoreMin = 0; scoreMax = 40 }
)
$legal = Call 'PUT' "/api/severity-rules/$($first.id)" $m1 @{ scoreBands = $legalBands }
Check 'QA-08' '合法四档整体调整成功' ($legal.Code -eq 200) "code=$($legal.Code) msg=$($legal.Msg)"
$restore = Call 'PUT' "/api/severity-rules/$($first.id)" $m1 @{ scoreBands = @(
    @{ severityCode = 'P0'; scoreMin = 85; scoreMax = 100 },
    @{ severityCode = 'P1'; scoreMin = 65; scoreMax = 84 },
    @{ severityCode = 'P2'; scoreMin = 40; scoreMax = 64 },
    @{ severityCode = 'P3'; scoreMin = 0; scoreMax = 39 }
) }
Check 'QA-08' '恢复默认四档区间' ($restore.Code -eq 200) "code=$($restore.Code)"
$afterRestore = Sql "SELECT GROUP_CONCAT(CONCAT(severity_code,':',score_min,'-',score_max) ORDER BY severity_code) FROM biz_severity_rule;"
Check 'QA-08' '区间已恢复为契约默认值' ($afterRestore -eq 'P0:85-100,P1:65-84,P2:40-64,P3:0-39') "after=$afterRestore"

Write-Host "`n=== QA-09 停用资产 ===" -ForegroundColor Cyan
$inc = Call 'POST' '/api/incidents' $r1 @{ title = '验收-停用资产提单'; description = '应当被拒绝'; assetId = $assetId; occurredAt = [DateTime]::UtcNow.AddMinutes(-5).ToString('yyyy-MM-ddTHH:mm:ssZ') }
Check 'QA-09' '基于停用资产上报返回 40001' ($inc.Code -eq 40001) "code=$($inc.Code) msg=$($inc.Msg)"
$hist = Call 'GET' '/api/incidents?incidentNo=INC20260101-X9999' $m1 $null
Check 'QA-09' '停用资产的存量工单仍可查询' ($hist.Code -eq 200 -and $hist.Data.total -eq 1) "code=$($hist.Code) total=$($hist.Data.total)"

Write-Host "`n=== 结果汇总 ===" -ForegroundColor Cyan
$results | Format-Table -AutoSize | Out-String | Write-Host
$pass = ($results | Where-Object { $_.结论 -eq 'PASS' }).Count
$fail = ($results | Where-Object { $_.结论 -eq 'FAIL' }).Count
Write-Host ("通过 $pass / 失败 $fail / 合计 " + $results.Count)
if ($fail -gt 0) { exit 1 }
