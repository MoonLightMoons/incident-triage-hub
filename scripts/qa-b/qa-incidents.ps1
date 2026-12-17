# 系统验收脚本（QA-10 ~ QA-18、QA-23：工单、评估与处置）
# 运行前请确认应用与 QA_DB 指向同一个库；脚本会先做一致性探针，不一致直接中止。
. "$PSScriptRoot\qa-env.ps1"

Add-Type -AssemblyName System.Net.Http
$results = [System.Collections.Generic.List[object]]::new()

function Check($id, $desc, $ok, $actual) {
    $state = if ($ok) { 'PASS' } else { 'FAIL' }
    $results.Add([pscustomobject]@{ 用例 = $id; 结论 = $state; 检查点 = $desc; 实测 = "$actual" })
    $color = if ($ok) { 'Green' } else { 'Red' }
    Write-Host ("  [{0}] {1}  {2}" -f $state, $id, $desc) -ForegroundColor $color
    if (-not $ok) { Write-Host ("        实测: " + $actual) -ForegroundColor Yellow }
}

trap {
    Write-Host "`n[异常] $($_.Exception.Message)" -ForegroundColor Red
    Clear-TestData
    exit 1
}

$r1 = Login 'r1'; $r2 = Login 'r2'; $a1 = Login 'a1'; $a2 = Login 'a2'; $m = Login 'm1'
Assert-AppDbAligned $m

Write-Host "`n=== QA-10 标准主线 ===" -ForegroundColor Cyan
$inc = New-TestIncident $r1 'QA10-主线'
$id = [long]$inc.Data.id; $aid = [long]$inc.Data.assessment.id
Check 'QA-10' '上报成功，状态 PENDING_TRIAGE、版本 0' ($inc.Code -eq 200 -and $inc.Data.status -eq 'PENDING_TRIAGE' -and $inc.Data.version -eq 0) "status=$($inc.Data.status) v=$($inc.Data.version)"
$t = Call 'POST' "/api/incidents/$id/triage" $a1 @{ version = 0; finalSeverity = $inc.Data.assessment.suggestedSeverity; assessmentId = $aid }
Check 'QA-10' '认领后 TRIAGED、版本 1，且返回定级快照' ($t.Code -eq 200 -and $t.Data.status -eq 'TRIAGED' -and $t.Data.version -eq 1 -and $t.Data.referenceAssessmentId -eq $aid) "status=$($t.Data.status) v=$($t.Data.version) ref=$($t.Data.referenceAssessmentId)"
$s = Call 'POST' "/api/incidents/$id/start" $a1 @{ version = 1 }
Check 'QA-10' '开始处置后 IN_PROGRESS、版本 2' ($s.Code -eq 200 -and $s.Data.version -eq 2) "status=$($s.Data.status) v=$($s.Data.version)"
$sv = Call 'POST' "/api/incidents/$id/submit-verify" $a1 @{ version = 2; repairSummary = '重启服务并回滚变更'; verifyMethod = '连续登录 10 次'; expectedResult = '全部成功'; costMinutes = 5 }
Check 'QA-10' '提请验证后 PENDING_VERIFY、版本 3' ($sv.Code -eq 200 -and $sv.Data.version -eq 3) "status=$($sv.Data.status) v=$($sv.Data.version)"
$v = Call 'POST' "/api/incidents/$id/verify" $r1 @{ version = 3; passed = $true }
Check 'QA-10' '复测通过后 RESOLVED、版本 4' ($v.Code -eq 200 -and $v.Data.version -eq 4) "status=$($v.Data.status) v=$($v.Data.version)"
$resolvedAt = Sql "SELECT resolved_at FROM biz_incident WHERE id=$id;"
$c = Call 'POST' "/api/incidents/$id/close" $m @{ version = 4 }
Check 'QA-10' '归档后 CLOSED、版本 5' ($c.Code -eq 200 -and $c.Data.version -eq 5) "status=$($c.Data.status) v=$($c.Data.version)"
$resolvedAt2 = Sql "SELECT resolved_at FROM biz_incident WHERE id=$id;"
Check 'QA-10' '归档不改变 resolved_at' ($resolvedAt -ne 'NULL' -and $resolvedAt -eq $resolvedAt2) "before=$resolvedAt after=$resolvedAt2"
$logs = Sql "SELECT COUNT(*) FROM biz_incident_status_log WHERE incident_id=$id;"
Check 'QA-10' '共生成 6 条状态日志' ([int]$logs -eq 6) "logs=$logs"

Write-Host "`n=== QA-11 查询与过滤 ===" -ForegroundColor Cyan
$byNo = Call 'GET' "/api/incidents?incidentNo=$($inc.Data.incidentNo)" $m $null
Check 'QA-11' '按工单号精确过滤' ($byNo.Code -eq 200 -and $byNo.Data.total -eq 1) "total=$($byNo.Data.total)"
$win = Call 'GET' '/api/incidents?createdFrom=2026-01-01T01:00:00Z&createdTo=2026-01-01T02:00:00Z&size=50' $m $null
Check 'QA-11' '创建时间窗左闭右开（含 E1、排除 X1）' ($win.Data.total -eq 6 -and -not ($win.Data.items | Where-Object { $_.incidentNo -eq 'INC20260101-X9999' })) "total=$($win.Data.total)"
$r2view = Call 'GET' '/api/incidents?size=50' $r2 $null
$leak = $r2view.Data.items | Where-Object { $_.reporterId -eq 1 }
Check 'QA-11' '归属过滤先于分页（r2 看不到 r1 的单）' ($null -eq $leak) "泄漏条数=$(($leak | Measure-Object).Count)"
$det = Call 'GET' "/api/incidents/$id" $m $null
Check 'QA-11' '详情不含手机号等敏感字段且时间带 Z' ($det.Code -eq 200 -and -not ($det.Raw -match 'phone|13800|password') -and $det.Raw -match '\d{2}:\d{2}:\d{2}Z') "code=$($det.Code)"

Write-Host "`n=== QA-12 入参与版本 ===" -ForegroundColor Cyan
$future = Call 'POST' '/api/incidents' $r1 @{ title = "$RunId 未来时间"; description = '未来时间'; assetId = 1; occurredAt = [DateTime]::UtcNow.AddDays(1).ToString('yyyy-MM-ddTHH:mm:ssZ') }
Check 'QA-12' '未来发生时间返回 40001' ($future.Code -eq 40001) "code=$($future.Code)"
$blank = Call 'POST' '/api/incidents' $r1 @{ title = "$RunId 空白描述"; description = '   '; assetId = 1; occurredAt = (NowUtc) }
Check 'QA-12' '全空白描述返回 40001' ($blank.Code -eq 40001) "code=$($blank.Code)"
$inc2 = New-TestIncident $r1 'QA12-补充'; $id2 = [long]$inc2.Data.id
$upd = Call 'PUT' "/api/incidents/$id2" $r1 @{ version = 0; description = '补充描述后的内容' }
Check 'QA-12' '补充描述后版本 +1' ($upd.Code -eq 200 -and $upd.Data.version -eq 1) "v=$($upd.Data.version)"
$stale = Call 'PUT' "/api/incidents/$id2" $r1 @{ version = 0; description = '旧版本再次修改' }
Check 'QA-12' '旧版本补充描述返回 40903' ($stale.Code -eq 40903) "code=$($stale.Code)"
$null = Call 'POST' "/api/incidents/$id2/triage" $a1 @{ version = 1; finalSeverity = $inc2.Data.assessment.suggestedSeverity; assessmentId = $inc2.Data.assessment.id }
$afterTriage = Call 'PUT' "/api/incidents/$id2" $r1 @{ version = 2; description = '认领后再修改' }
Check 'QA-12' '认领后补充描述返回 40901' ($afterTriage.Code -eq 40901) "code=$($afterTriage.Code)"

Write-Host "`n=== QA-13 复测打回 ===" -ForegroundColor Cyan
$inc3 = New-TestIncident $r1 'QA13-打回'; $id3 = [long]$inc3.Data.id
$null = Call 'POST' "/api/incidents/$id3/triage" $a1 @{ version = 0; finalSeverity = $inc3.Data.assessment.suggestedSeverity; assessmentId = $inc3.Data.assessment.id }
$null = Call 'POST' "/api/incidents/$id3/start" $a1 @{ version = 1 }
$null = Call 'POST' "/api/incidents/$id3/submit-verify" $a1 @{ version = 2; repairSummary = '第一轮修复'; verifyMethod = '登录测试'; expectedResult = '可登录' }
$noReason = Call 'POST' "/api/incidents/$id3/verify" $r1 @{ version = 3; passed = $false }
Check 'QA-13' '打回未填原因返回 40001' ($noReason.Code -eq 40001) "code=$($noReason.Code)"
$reject = Call 'POST' "/api/incidents/$id3/verify" $r1 @{ version = 3; passed = $false; reason = '登录仍然失败' }
Check 'QA-13' '合法打回后回到 IN_PROGRESS' ($reject.Code -eq 200 -and $reject.Data.status -eq 'IN_PROGRESS') "status=$($reject.Data.status)"
$rAt = Sql "SELECT resolved_at FROM biz_incident WHERE id=$id3;"
Check 'QA-13' '打回后 resolved_at 保持为空' ($rAt -eq 'NULL' -or $rAt -eq '') "resolved_at=$rAt"
$null = Call 'POST' "/api/incidents/$id3/submit-verify" $a1 @{ version = 4; repairSummary = '第二轮修复'; verifyMethod = '再次登录'; expectedResult = '可登录' }
$pass2 = Call 'POST' "/api/incidents/$id3/verify" $r1 @{ version = 5; passed = $true }
Check 'QA-13' '第二轮复测通过' ($pass2.Code -eq 200 -and $pass2.Data.status -eq 'RESOLVED') "status=$($pass2.Data.status)"
$tl = Call 'GET' "/api/incidents/$id3/timeline?size=50" $a1 $null
$rejectEntry = $tl.Data.items | Where-Object { $_.entryType -eq 'STATUS' -and $_.toStatus -eq 'IN_PROGRESS' -and $_.remark }
$verifyCount = ($tl.Data.items | Where-Object { $_.entryType -eq 'STATUS' -and $_.toStatus -eq 'PENDING_VERIFY' }).Count
Check 'QA-13' '时间轴含打回原因与两轮提请验证' (($null -ne $rejectEntry) -and $verifyCount -eq 2) "打回原因存在=$([bool]$rejectEntry) 提请次数=$verifyCount"

Write-Host "`n=== QA-14 撤回与驳回 ===" -ForegroundColor Cyan
$inc4 = New-TestIncident $r1 'QA14-撤回'; $id4 = [long]$inc4.Data.id
$noR = Call 'POST' "/api/incidents/$id4/cancel" $r1 @{ version = 0 }
Check 'QA-14' '撤回未填原因返回 40001' ($noR.Code -eq 40001) "code=$($noR.Code)"
$cancel = Call 'POST' "/api/incidents/$id4/cancel" $r1 @{ version = 0; reason = '问题自行恢复' }
Check 'QA-14' '撤回后进入 CANCELLED' ($cancel.Code -eq 200 -and $cancel.Data.status -eq 'CANCELLED') "status=$($cancel.Data.status)"
$pool = Call 'GET' '/api/incidents?status=PENDING_TRIAGE&size=50' $a1 $null
Check 'QA-14' '撤回后退出待分诊池' (($pool.Data.items | Where-Object { $_.id -eq $id4 }).Count -eq 0) '已退出'
$notify = Call 'POST' "/api/incidents/$id4/triage" $a1 @{ version = 1; finalSeverity = 'P2' }
Check 'QA-14' '对已撤回工单继续流转被拒（40901/40302）' ($notify.Code -eq 40901 -or $notify.Code -eq 40302) "code=$($notify.Code)"
$inc5 = New-TestIncident $r2 'QA14-驳回'; $id5 = [long]$inc5.Data.id
$noRj = Call 'POST' "/api/incidents/$id5/reject" $a1 @{ version = 0 }
Check 'QA-14' '驳回未填原因返回 40001' ($noRj.Code -eq 40001) "code=$($noRj.Code)"
$rj = Call 'POST' "/api/incidents/$id5/reject" $a1 @{ version = 0; reason = '重复报障' }
Check 'QA-14' '驳回后进入 REJECTED' ($rj.Code -eq 200 -and $rj.Data.status -eq 'REJECTED') "status=$($rj.Data.status)"
$tl5 = Call 'GET' "/api/incidents/$id5/timeline" $m $null
$rjEntry = $tl5.Data.items | Where-Object { $_.entryType -eq 'STATUS' -and $_.toStatus -eq 'REJECTED' }
Check 'QA-14' '时间轴可查驳回原因' ($null -ne $rjEntry -and $rjEntry.remark) "remark_len=$($rjEntry.remark.Length)"

Write-Host "`n=== QA-15 越权与跳步 ===" -ForegroundColor Cyan
$crossRead = Call 'GET' "/api/incidents/$id" $r2 $null
Check 'QA-15' 'R2 读取 R1 的工单返回 40302' ($crossRead.Code -eq 40302) "code=$($crossRead.Code)"
$inc6 = New-TestIncident $r1 'QA15-越权'; $id6 = [long]$inc6.Data.id
$null = Call 'POST' "/api/incidents/$id6/triage" $a1 @{ version = 0; finalSeverity = $inc6.Data.assessment.suggestedSeverity; assessmentId = $inc6.Data.assessment.id }
Check 'QA-15' 'A2 操作 A1 负责的工单返回 40302' ((Call 'POST' "/api/incidents/$id6/start" $a2 @{ version = 1 }).Code -eq 40302) '40302'
Check 'QA-15' '管理员代验返回 40301' ((Call 'POST' "/api/incidents/$id6/verify" $m @{ version = 1; passed = $true }).Code -eq 40301) '40301'
$skip = Call 'POST' "/api/incidents/$id6/submit-verify" $a1 @{ version = 1; repairSummary = 'x'; verifyMethod = 'y'; expectedResult = 'z' }
Check 'QA-15' '跳过开始处置直接提请验证返回 40901' ($skip.Code -eq 40901) "code=$($skip.Code)"
$vAfter = Sql "SELECT version FROM biz_incident WHERE id=$id6;"
Check 'QA-15' '被拦截请求未产生写入' ($vAfter -eq '1') "version=$vAfter"
$null = Call 'POST' "/api/incidents/$id6/start" $a1 @{ version = 1 }
$dupStart = Call 'POST' "/api/incidents/$id6/start" $a1 @{ version = 2 }
Check 'QA-15' 'IN_PROGRESS 下重复 start 返回 40901' ($dupStart.Code -eq 40901) "code=$($dupStart.Code)"
$earlyVerify = Call 'POST' "/api/incidents/$id6/verify" $r1 @{ version = 2; passed = $false; reason = '尚未提请验证' }
Check 'QA-15' 'IN_PROGRESS 下提前 verify 返回 40901' ($earlyVerify.Code -eq 40901) "code=$($earlyVerify.Code)"
$null = Call 'POST' "/api/incidents/$id6/submit-verify" $a1 @{ version = 2; repairSummary = '修复'; verifyMethod = '登录'; expectedResult = '正常' }
$pvStart = Call 'POST' "/api/incidents/$id6/start" $a1 @{ version = 3 }
Check 'QA-15' 'PENDING_VERIFY 下 start 返回 40901（曾误报 40903）' ($pvStart.Code -eq 40901) "code=$($pvStart.Code)"

Write-Host "`n=== QA-16 并发防重（固定分钟 + 数据库核对）===" -ForegroundColor Cyan
$dupOk = 0
for ($i = 1; $i -le 5; $i++) {
    $title = "$RunId QA16-并发-$i"
    $body = @{ title = $title; description = '并发防重'; assetId = 2; occurredAt = (NowUtc) } | ConvertTo-Json -Compress
    $c1 = New-Object System.Net.Http.HttpClient; $c2 = New-Object System.Net.Http.HttpClient
    $c1.DefaultRequestHeaders.Add('Authorization', "Bearer $r1"); $c2.DefaultRequestHeaders.Add('Authorization', "Bearer $r1")
    $t1 = $c1.PostAsync("$BaseUrl/api/incidents", (New-Object System.Net.Http.StringContent($body, [Text.Encoding]::UTF8, 'application/json')))
    $t2 = $c2.PostAsync("$BaseUrl/api/incidents", (New-Object System.Net.Http.StringContent($body, [Text.Encoding]::UTF8, 'application/json')))
    [System.Threading.Tasks.Task]::WaitAll(@($t1, $t2))
    $j1 = $t1.Result.Content.ReadAsStringAsync().Result | ConvertFrom-Json
    $j2 = $t2.Result.Content.ReadAsStringAsync().Result | ConvertFrom-Json
    $c1.Dispose(); $c2.Dispose()
    $codes = @($j1.code, $j2.code)
    $win = ($codes | Where-Object { $_ -eq 200 }).Count -eq 1 -and ($codes | Where-Object { $_ -eq 40902 }).Count -eq 1
    $successId = @($j1, $j2) | Where-Object { $_.code -eq 200 } | ForEach-Object { [long]$_.data.id } | Select-Object -First 1
    $dbOk = $false
    if ($win -and $successId) {
        Register-Incident $successId
        $cnt = Sql "SELECT COUNT(*) FROM biz_incident WHERE title='$title';"
        $ass = Sql "SELECT COUNT(*) FROM biz_ai_assessment WHERE incident_id=$successId;"
        $log = Sql "SELECT COUNT(*) FROM biz_incident_status_log WHERE incident_id=$successId AND from_status IS NULL;"
        $dbOk = ($cnt -eq '1' -and $ass -eq '1' -and $log -eq '1')
    }
    if ($win -and $dbOk) { $dupOk++ }
}
Check 'QA-16' '并发 5 轮：每轮 1 成功 + 1 个 40902，且工单/评估/初始日志各仅 1 条' ($dupOk -eq 5) "通过 $dupOk / 5"

Write-Host "`n=== QA-17 并发认领与互斥 ===" -ForegroundColor Cyan
$inc7 = New-TestIncident $r1 'QA17-抢单'; $id7 = [long]$inc7.Data.id; $aid7 = [long]$inc7.Data.assessment.id
$body = @{ version = 0; finalSeverity = $inc7.Data.assessment.suggestedSeverity; assessmentId = $aid7 } | ConvertTo-Json -Compress
$c1 = New-Object System.Net.Http.HttpClient; $c2 = New-Object System.Net.Http.HttpClient
$c1.DefaultRequestHeaders.Add('Authorization', "Bearer $a1"); $c2.DefaultRequestHeaders.Add('Authorization', "Bearer $a2")
$t1 = $c1.PostAsync("$BaseUrl/api/incidents/$id7/triage", (New-Object System.Net.Http.StringContent($body, [Text.Encoding]::UTF8, 'application/json')))
$t2 = $c2.PostAsync("$BaseUrl/api/incidents/$id7/triage", (New-Object System.Net.Http.StringContent($body, [Text.Encoding]::UTF8, 'application/json')))
[System.Threading.Tasks.Task]::WaitAll(@($t1, $t2))
$codes = @()
foreach ($t in @($t1, $t2)) { $codes += ($t.Result.Content.ReadAsStringAsync().Result | ConvertFrom-Json).code }
$c1.Dispose(); $c2.Dispose()
Check 'QA-17' '并发认领：一方 200、失利方严格 40903' ((($codes | Where-Object { $_ -eq 200 }).Count -eq 1) -and (($codes | Where-Object { $_ -eq 40903 }).Count -eq 1)) "codes=$($codes -join ',')"
$state7 = Sql "SELECT CONCAT(status,'/',version) FROM biz_incident WHERE id=$id7;"
Check 'QA-17' '失败方未残留（版本 1、仅一个处理人）' ($state7 -eq 'TRIAGED/1') "state=$state7"

Write-Host "`n=== QA-18 事务回滚（定向注入：状态日志表不可写）===" -ForegroundColor Cyan
# 故障注入会临时改动表结构，只允许在独立验收库执行；开发库上一律跳过并说明原因。
if ($Db -eq 'incident_triage_dev') {
    Write-Host "  [SKIP] 故障注入仅允许在独立验收库执行（当前为 $Db）。" -ForegroundColor Yellow
    Write-Host "         创建 incident_triage_qa 并设置 QA_DB 后，本项会自动执行。" -ForegroundColor Yellow
} else {
    $halt = 'biz_incident_status_log_halt'

    # 1) 上报：写入状态日志失败 → 整体回滚
    $before = Sql "SELECT CONCAT((SELECT COUNT(*) FROM biz_incident),'/',(SELECT COUNT(*) FROM biz_ai_assessment),'/',(SELECT COUNT(*) FROM biz_incident_status_log));"
    $injectCreate = $null
    try {
        Sql "RENAME TABLE biz_incident_status_log TO $halt;"
        $injectCreate = Call 'POST' '/api/incidents' $r1 @{ title = "$RunId 注入-上报"; description = '整体回滚'; assetId = 1; occurredAt = (NowUtc) }
    } finally {
        # 无论请求是否异常，都必须把表名改回去，否则后续工单流转会全部失败
        SqlSafe "RENAME TABLE $halt TO biz_incident_status_log;"
    }
    $restored = Sql "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$Db' AND table_name='biz_incident_status_log';"
    $after = Sql "SELECT CONCAT((SELECT COUNT(*) FROM biz_incident),'/',(SELECT COUNT(*) FROM biz_ai_assessment),'/',(SELECT COUNT(*) FROM biz_incident_status_log));"
    Check 'QA-18' '上报写入日志失败：50000 且无孤立数据' ($injectCreate -and $injectCreate.Code -eq 50000 -and $before -eq $after) "code=$($injectCreate.Code) $before→$after"
    Check 'QA-18' '注入结束状态日志表已恢复' ($restored -eq '1') "table_exists=$restored"

    # 2) 提请验证：写入状态日志失败 → 保持 IN_PROGRESS、无 REPAIR
    $inc8 = New-TestIncident $r1 'QA18-注入-提请验证'; $id8 = [long]$inc8.Data.id
    $null = Call 'POST' "/api/incidents/$id8/triage" $a1 @{ version = 0; finalSeverity = $inc8.Data.assessment.suggestedSeverity; assessmentId = $inc8.Data.assessment.id }
    $null = Call 'POST' "/api/incidents/$id8/start" $a1 @{ version = 1 }
    $injectSubmit = $null
    try {
        Sql "RENAME TABLE biz_incident_status_log TO $halt;"
        $injectSubmit = Call 'POST' "/api/incidents/$id8/submit-verify" $a1 @{ version = 2; repairSummary = '尝试修复'; verifyMethod = '登录'; expectedResult = '正常' }
    } finally {
        SqlSafe "RENAME TABLE $halt TO biz_incident_status_log;"
    }
    $restored2 = Sql "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$Db' AND table_name='biz_incident_status_log';"
    $state8 = Sql "SELECT CONCAT(status,'/',version) FROM biz_incident WHERE id=$id8;"
    $repair8 = Sql "SELECT COUNT(*) FROM biz_incident_action WHERE incident_id=$id8 AND action_type='REPAIR';"
    Check 'QA-18' '提请验证写入日志失败：保持 IN_PROGRESS、版本不变、无 REPAIR' ($injectSubmit -and $injectSubmit.Code -eq 50000 -and $state8 -eq 'IN_PROGRESS/2' -and $repair8 -eq '0') "code=$($injectSubmit.Code) state=$state8 repair=$repair8"
    Check 'QA-18' '第二次注入后表结构同样已恢复' ($restored2 -eq '1') "table_exists=$restored2"
}

Write-Host "`n=== QA-23 处置记录与时间轴 ===" -ForegroundColor Cyan
$inc9 = New-TestIncident $r1 'QA23-处置'; $id9 = [long]$inc9.Data.id
$null = Call 'POST' "/api/incidents/$id9/triage" $a1 @{ version = 0; finalSeverity = $inc9.Data.assessment.suggestedSeverity; assessmentId = $inc9.Data.assessment.id }
$null = Call 'POST' "/api/incidents/$id9/start" $a1 @{ version = 1 }
$act1 = Call 'POST' "/api/incidents/$id9/actions" $a1 @{ actionType = 'DIAGNOSE'; actionDetail = '排查日志'; costMinutes = 3 }
Check 'QA-23' 'IN_PROGRESS 下追加记录成功' ($act1.Code -eq 200) "code=$($act1.Code)"
$afterAct = Sql "SELECT CONCAT(status,'/',version) FROM biz_incident WHERE id=$id9;"
Check 'QA-23' '追加记录不改变状态与版本' ($afterAct -eq 'IN_PROGRESS/2') "state=$afterAct"
$null = Call 'POST' "/api/incidents/$id9/submit-verify" $a1 @{ version = 2; repairSummary = '修复完成'; verifyMethod = '登录测试'; expectedResult = '可登录' }
$late = Call 'POST' "/api/incidents/$id9/actions" $a1 @{ actionType = 'NOTIFY'; actionDetail = '通报业务方' }
Check 'QA-23' '离开 IN_PROGRESS 后追加返回 40901' ($late.Code -eq 40901) "code=$($late.Code)"

# 并发：先发提请验证，稍后再追加 → 必须 40901 且不新增处置记录
$inc10 = New-TestIncident $r1 'QA23-并发追加'; $id10 = [long]$inc10.Data.id
$null = Call 'POST' "/api/incidents/$id10/triage" $a1 @{ version = 0; finalSeverity = $inc10.Data.assessment.suggestedSeverity; assessmentId = $inc10.Data.assessment.id }
$null = Call 'POST' "/api/incidents/$id10/start" $a1 @{ version = 1 }
$actsBefore = Sql "SELECT COUNT(*) FROM biz_incident_action WHERE incident_id=$id10;"
$cv = New-Object System.Net.Http.HttpClient; $cv.DefaultRequestHeaders.Add('Authorization', "Bearer $a1")
$bodyV = @{ version = 2; repairSummary = '并发验证修复'; verifyMethod = '登录'; expectedResult = '正常' } | ConvertTo-Json -Compress
$tv = $cv.PostAsync("$BaseUrl/api/incidents/$id10/submit-verify", (New-Object System.Net.Http.StringContent($bodyV, [Text.Encoding]::UTF8, 'application/json')))
Start-Sleep -Milliseconds 150
$lateAct = Call 'POST' "/api/incidents/$id10/actions" $a1 @{ actionType = 'NOTIFY'; actionDetail = '并发追加应被拒' }
$jv = $tv.Result.Content.ReadAsStringAsync().Result | ConvertFrom-Json
$cv.Dispose()
$actsAfter = Sql "SELECT COUNT(*) FROM biz_incident_action WHERE incident_id=$id10;"
Check 'QA-23' '并发：提请验证先提交后，追加返回 40901 且无残留记录' ($jv.code -eq 200 -and $lateAct.Code -eq 40901 -and [int]$actsAfter -eq [int]$actsBefore + 1) "verify=$($jv.code) append=$($lateAct.Code) actions=$actsBefore→$actsAfter"

# 同刻排序：把 IN_PROGRESS 日志时间改成与 DIAGNOSE 记录完全相同
$actId = Sql "SELECT MIN(id) FROM biz_incident_action WHERE incident_id=$id9 AND action_type='DIAGNOSE';"
Sql "UPDATE biz_incident_status_log SET created_at=(SELECT created_at FROM biz_incident_action WHERE id=$actId) WHERE incident_id=$id9 AND to_status='IN_PROGRESS';" | Out-Null
$same = Call 'GET' "/api/incidents/$id9/timeline?size=50" $a1 $null
$entries = @($same.Data.items)
$ai = -1; $si = -1
for ($k = 0; $k -lt $entries.Count; $k++) {
    if ($entries[$k].entryType -eq 'ACTION' -and $entries[$k].id -eq [long]$actId) { $ai = $k }
    if ($entries[$k].entryType -eq 'STATUS' -and $entries[$k].toStatus -eq 'IN_PROGRESS') { $si = $k }
}
Check 'QA-23' '同一时刻 ACTION 排在 STATUS 之前' ($ai -ge 0 -and $si -ge 0 -and $ai -lt $si) "ACTION@$ai STATUS@$si"
$orderOk = $true
for ($k = 1; $k -lt $entries.Count; $k++) {
    $prev = $entries[$k-1]; $cur = $entries[$k]
    if ([datetime]$cur.createdAt -lt [datetime]$prev.createdAt) { $orderOk = $false; break }
    # 同一时刻、同一类型：ID 必须升序
    if ([datetime]$cur.createdAt -eq [datetime]$prev.createdAt -and $cur.entryType -eq $prev.entryType -and [long]$cur.id -lt [long]$prev.id) { $orderOk = $false; break }
}
Check 'QA-23' '整体时间不减，且同刻同类型按 ID 升序' $orderOk "条数=$($entries.Count)"
$repair = $entries | Where-Object { $_.entryType -eq 'ACTION' -and $_.actionType -eq 'REPAIR' }
Check 'QA-23' '修复记录含验证方法与预期结果' ($repair -and $repair.verifyMethod -and $repair.expectedResult) "verifyMethod=$($repair.verifyMethod)"

Clear-TestData
Restore-AdminStatus $m

$pass = ($results | Where-Object { $_.结论 -eq 'PASS' }).Count
$fail = ($results | Where-Object { $_.结论 -eq 'FAIL' }).Count
Write-Host "`n=== 结果汇总 ===" -ForegroundColor Cyan
$results | Where-Object { $_.结论 -eq 'FAIL' } | Format-Table -AutoSize | Out-String | Write-Host
Write-Host ("通过 $pass / 失败 $fail / 合计 " + $results.Count)
if ($fail -gt 0) { exit 1 }
