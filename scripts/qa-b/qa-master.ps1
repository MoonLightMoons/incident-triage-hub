# 系统验收脚本（QA-07 ~ QA-09：资产、分级规则、停用资产）
. "$PSScriptRoot\qa-env.ps1"

$results = [System.Collections.Generic.List[object]]::new()
$script:AssetId = $null
$script:AssetCode = $null
$ruleSnapshot = $null

function Check($id, $desc, $ok, $actual) {
    $state = if ($ok) { 'PASS' } else { 'FAIL' }
    $results.Add([pscustomobject]@{ 用例 = $id; 结论 = $state; 检查点 = $desc; 实测 = "$actual" })
    $color = if ($ok) { 'Green' } else { 'Red' }
    Write-Host ("  [{0}] {1}  {2}" -f $state, $id, $desc) -ForegroundColor $color
    if (-not $ok) { Write-Host ("        实测: " + $actual) -ForegroundColor Yellow }
}

# 只清理本轮创建的资产及其审计记录；分级规则在正常路径末尾恢复，异常时也尝试恢复
function Clear-MasterData {
    if ($script:AssetId -and $script:AssetCode) {
        SqlSafe "DELETE FROM sys_admin_audit_log WHERE target_type='ASSET' AND target_id=$($script:AssetId);" | Out-Null
        # ID 与本轮生成的资产编码同时匹配才删除
        SqlSafe "DELETE FROM biz_asset WHERE id=$($script:AssetId) AND asset_code='$($script:AssetCode)';" | Out-Null
        Write-Host ("  已清理测试资产 #$($script:AssetId)") -ForegroundColor DarkGray
    }
    if ($ruleSnapshot) {
        $bands = @(
            @{ severityCode = 'P0'; scoreMin = 85; scoreMax = 100 },
            @{ severityCode = 'P1'; scoreMin = 65; scoreMax = 84 },
            @{ severityCode = 'P2'; scoreMin = 40; scoreMax = 64 },
            @{ severityCode = 'P3'; scoreMin = 0; scoreMax = 39 }
        )
        $firstId = SqlSafe "SELECT id FROM biz_severity_rule ORDER BY severity_code LIMIT 1;"
        $null = Call 'PUT' "/api/severity-rules/$firstId" $m1 @{ scoreBands = $bands }
    }
    Clear-TestData
}

trap {
    Write-Host "`n[异常] $($_.Exception.Message)" -ForegroundColor Red
    Clear-MasterData
    exit 1
}

$m1 = Login 'm1'; $r1 = Login 'r1'
Assert-AppDbAligned $m1
$code = "$RunId-AS"

Write-Host "`n=== QA-07 资产管理 ===" -ForegroundColor Cyan
$create = Call 'POST' '/api/assets' $m1 @{ assetCode = $code; assetName = '验收测试资产'; category = '测试'; criticality = 3; slaResponseMin = 30 }
Check 'QA-07' '管理员新增资产成功' ($create.Code -eq 200 -and $create.Data.assetCode -eq $code) "code=$($create.Code) id=$($create.Data.id)"
$script:AssetId = [long]$create.Data.id
$script:AssetCode = $code
$dupCode = Call 'POST' '/api/assets' $m1 @{ assetCode = $code; assetName = '重复编码'; category = '测试'; criticality = 3; slaResponseMin = 30 }
Check 'QA-07' '重复资产编码返回 40904' ($dupCode.Code -eq 40904) "code=$($dupCode.Code)"
Check 'QA-07' '非管理员新增资产返回 40301' ((Call 'POST' '/api/assets' $r1 @{ assetCode = "$code-X"; assetName = '越权'; category = '测试'; criticality = 3; slaResponseMin = 30 }).Code -eq 40301) '40301'
$update = Call 'PUT' "/api/assets/$($script:AssetId)" $m1 @{ assetName = '验收测试资产（改名）'; criticality = 4 }
Check 'QA-07' '修改资产成功' ($update.Code -eq 200 -and $update.Data.criticality -eq 4) "criticality=$($update.Data.criticality)"
$disable = Call 'PUT' "/api/assets/$($script:AssetId)" $m1 @{ status = 0 }
Check 'QA-07' '停用资产成功' ($disable.Code -eq 200 -and $disable.Data.status -eq 0) "status=$($disable.Data.status)"
$listR = Call 'GET' '/api/assets?page=1&size=50' $r1 $null
$hidden = -not ($listR.Data.items | Where-Object { $_.id -eq $script:AssetId })
Check 'QA-07' '普通用户目录中隐藏停用资产' ($listR.Code -eq 200 -and $hidden) "隐藏=$hidden"
Check 'QA-07' '普通用户按 ID 查停用资产返回 40401' ((Call 'GET' "/api/assets/$($script:AssetId)" $r1 $null).Code -eq 40401) '40401'
$audit = Sql "SELECT COUNT(*) FROM sys_admin_audit_log WHERE target_type='ASSET' AND target_id=$($script:AssetId);"
Check 'QA-07' '资产变更写入管理审计（限定目标类型与本次 ID）' ([int]$audit -ge 3) "audit_rows=$audit"

Write-Host "`n=== QA-08 分级规则 ===" -ForegroundColor Cyan
$rules = Call 'GET' '/api/severity-rules' $m1 $null
Check 'QA-08' '可查询四档规则' ($rules.Code -eq 200 -and $rules.Data.Count -eq 4) "count=$($rules.Data.Count)"
$first = $rules.Data[0]
$ruleSnapshot = $rules.Data
Check 'QA-08' '修改单档说明成功' ((Call 'PUT' "/api/severity-rules/$($first.id)" $m1 @{ slaResolveHours = $first.slaResolveHours }).Code -eq 200) '200'
$missing = Call 'PUT' "/api/severity-rules/$($first.id)" $m1 @{ scoreBands = @(
    @{ severityCode = 'P0'; scoreMin = 85; scoreMax = 100 },
    @{ severityCode = 'P1'; scoreMin = 65; scoreMax = 84 },
    @{ severityCode = 'P2'; scoreMin = 40; scoreMax = 64 }) }
Check 'QA-08' '缺档的四档区间返回 40001' ($missing.Code -eq 40001) "code=$($missing.Code)"
$afterBad = Sql "SELECT GROUP_CONCAT(CONCAT(severity_code,':',score_min,'-',score_max) ORDER BY severity_code) FROM biz_severity_rule;"
Check 'QA-08' '非法提交未产生部分更新' ($afterBad -eq 'P0:85-100,P1:65-84,P2:40-64,P3:0-39') "after=$afterBad"
$gap = Call 'PUT' "/api/severity-rules/$($first.id)" $m1 @{ scoreBands = @(
    @{ severityCode = 'P0'; scoreMin = 85; scoreMax = 100 },
    @{ severityCode = 'P1'; scoreMin = 65; scoreMax = 84 },
    @{ severityCode = 'P2'; scoreMin = 40; scoreMax = 63 },
    @{ severityCode = 'P3'; scoreMin = 0; scoreMax = 39 }) }
Check 'QA-08' '断档区间返回 40001' ($gap.Code -eq 40001) "code=$($gap.Code)"
$overlap = Call 'PUT' "/api/severity-rules/$($first.id)" $m1 @{ scoreBands = @(
    @{ severityCode = 'P0'; scoreMin = 85; scoreMax = 100 },
    @{ severityCode = 'P1'; scoreMin = 60; scoreMax = 84 },
    @{ severityCode = 'P2'; scoreMin = 40; scoreMax = 64 },
    @{ severityCode = 'P3'; scoreMin = 0; scoreMax = 39 }) }
Check 'QA-08' '重叠区间返回 40001' ($overlap.Code -eq 40001) "code=$($overlap.Code)"
$legal = Call 'PUT' "/api/severity-rules/$($first.id)" $m1 @{ scoreBands = @(
    @{ severityCode = 'P0'; scoreMin = 86; scoreMax = 100 },
    @{ severityCode = 'P1'; scoreMin = 66; scoreMax = 85 },
    @{ severityCode = 'P2'; scoreMin = 41; scoreMax = 65 },
    @{ severityCode = 'P3'; scoreMin = 0; scoreMax = 40 }) }
Check 'QA-08' '合法四档整体调整成功' ($legal.Code -eq 200) "code=$($legal.Code)"
$restore = Call 'PUT' "/api/severity-rules/$($first.id)" $m1 @{ scoreBands = @(
    @{ severityCode = 'P0'; scoreMin = 85; scoreMax = 100 },
    @{ severityCode = 'P1'; scoreMin = 65; scoreMax = 84 },
    @{ severityCode = 'P2'; scoreMin = 40; scoreMax = 64 },
    @{ severityCode = 'P3'; scoreMin = 0; scoreMax = 39 }) }
$ruleSnapshot = $null
Check 'QA-08' '恢复默认四档区间' ($restore.Code -eq 200) "code=$($restore.Code)"
$afterRestore = Sql "SELECT GROUP_CONCAT(CONCAT(severity_code,':',score_min,'-',score_max) ORDER BY severity_code) FROM biz_severity_rule;"
Check 'QA-08' '区间已恢复为契约默认值' ($afterRestore -eq 'P0:85-100,P1:65-84,P2:40-64,P3:0-39') "after=$afterRestore"

Write-Host "`n=== QA-09 停用资产 ===" -ForegroundColor Cyan
$inc = Call 'POST' '/api/incidents' $r1 @{ title = "$RunId 停用资产提单"; description = '应被拒绝'; assetId = $script:AssetId; occurredAt = (NowUtc) }
Check 'QA-09' '基于停用资产上报返回 40001' ($inc.Code -eq 40001) "code=$($inc.Code)"
$hist = Call 'GET' '/api/incidents?incidentNo=INC20260101-X9999' $m1 $null
Check 'QA-09' '停用资产的存量工单仍可查询' ($hist.Code -eq 200 -and $hist.Data.total -eq 1) "total=$($hist.Data.total)"

Clear-MasterData
$pass = ($results | Where-Object { $_.结论 -eq 'PASS' }).Count
$fail = ($results | Where-Object { $_.结论 -eq 'FAIL' }).Count
Write-Host "`n=== 结果汇总 ===" -ForegroundColor Cyan
$results | Where-Object { $_.结论 -eq 'FAIL' } | Format-Table -AutoSize | Out-String | Write-Host
Write-Host ("通过 $pass / 失败 $fail / 合计 " + $results.Count)
if ($fail -gt 0) { exit 1 }
