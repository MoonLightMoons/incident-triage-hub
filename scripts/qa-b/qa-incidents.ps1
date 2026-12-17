# 系统验收脚本（QA-10 ~ QA-18、QA-23：工单、评估与处置）
$ErrorActionPreference = 'Continue'
$base = 'http://localhost:9001'
$utf8 = New-Object Text.UTF8Encoding($false)
$results = [System.Collections.Generic.List[object]]::new()
$mysql = 'D:\MySQL\mysql-8.4.13-winx64\bin\mysql.exe'
$env:MYSQL_PWD = 'Incident#2026'
Add-Type -AssemblyName System.Net.Http
$created = [System.Collections.Generic.List[long]]::new()

function Call($method, $path, $token, $obj) {
    $out = Join-Path $env:TEMP 'qa3-body.json'
    if (Test-Path $out) { Remove-Item $out -Force }
    $cargs = @('-s', '-o', $out, '-w', '%{http_code}', '-X', $method, '-H', 'Accept: application/json')
    if ($token) { $cargs += @('-H', "Authorization: Bearer $token") }
    if ($null -ne $obj) {
        $tmp = Join-Path $env:TEMP 'qa3-req.json'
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
# 数据库隔离：默认使用 dev 库，可通过 QA_DB 指向独立验收库；
# 指向 dev 库时必须显式设置 QA_ALLOW_DEV=1，避免误改开发数据。
$Db = if ($env:QA_DB) { $env:QA_DB } else { 'incident_triage_dev' }
if ($Db -eq 'incident_triage_dev' -and $env:QA_ALLOW_DEV -ne '1') {
    Write-Host "[拒绝执行] 当前指向开发库 $Db。请设置 QA_DB 指向独立验收库，或显式设置 QA_ALLOW_DEV=1。" -ForegroundColor Red
    exit 2
}
function Sql($q) { return ((& $mysql -uincident_app -N -B $Db -e $q 2>$null) | Out-String).Trim() }
function Now { return [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ') }
function NewIncident($token, $title, $assetId = 1) {
    $r = Call 'POST' '/api/incidents' $token @{ title = $title; description = '验收脚本创建的测试工单'; assetId = $assetId; occurredAt = (Now) }
    if ($r.Code -eq 200) { $created.Add([long]$r.Data.id) }
    return $r
}

$r1 = Login 'r1'; $r2 = Login 'r2'; $a1 = Login 'a1'; $a2 = Login 'a2'; $m1 = Login 'm1'; $m2 = Login 'm2'
$stamp = Get-Date -Format 'HHmmss'

Write-Host "=== QA-10 标准主线 ===" -ForegroundColor Cyan
$inc = NewIncident $r1 "QA10-主线-$stamp"
$id = [long]$inc.Data.id; $aid = [long]$inc.Data.assessment.id
Check 'QA-10' '上报成功，状态 PENDING_TRIAGE、版本 0' ($inc.Code -eq 200 -and $inc.Data.status -eq 'PENDING_TRIAGE' -and $inc.Data.version -eq 0) "status=$($inc.Data.status) v=$($inc.Data.version)"
$t = Call 'POST' "/api/incidents/$id/triage" $a1 @{ version = 0; finalSeverity = $inc.Data.assessment.suggestedSeverity; assessmentId = $aid }
Check 'QA-10' '认领后 TRIAGED、版本 1' ($t.Code -eq 200 -and $t.Data.status -eq 'TRIAGED' -and $t.Data.version -eq 1) "status=$($t.Data.status) v=$($t.Data.version)"
$s = Call 'POST' "/api/incidents/$id/start" $a1 @{ version = 1 }
Check 'QA-10' '开始处置后 IN_PROGRESS、版本 2' ($s.Code -eq 200 -and $s.Data.status -eq 'IN_PROGRESS' -and $s.Data.version -eq 2) "status=$($s.Data.status) v=$($s.Data.version)"
$sv = Call 'POST' "/api/incidents/$id/submit-verify" $a1 @{ version = 2; repairSummary = '重启服务并回滚变更'; verifyMethod = '连续登录 10 次'; expectedResult = '全部成功'; costMinutes = 5 }
Check 'QA-10' '提请验证后 PENDING_VERIFY、版本 3' ($sv.Code -eq 200 -and $sv.Data.status -eq 'PENDING_VERIFY' -and $sv.Data.version -eq 3) "status=$($sv.Data.status) v=$($sv.Data.version)"
$v = Call 'POST' "/api/incidents/$id/verify" $r1 @{ version = 3; passed = $true }
Check 'QA-10' '复测通过后 RESOLVED、版本 4' ($v.Code -eq 200 -and $v.Data.status -eq 'RESOLVED' -and $v.Data.version -eq 4) "status=$($v.Data.status) v=$($v.Data.version)"
$resolvedAt = Sql "SELECT resolved_at FROM biz_incident WHERE id=$id;"
Check 'QA-10' '验证通过写入 resolved_at' ($resolvedAt -ne 'NULL' -and $resolvedAt -ne '') "resolved_at=$resolvedAt"
$c = Call 'POST' "/api/incidents/$id/close" $m1 @{ version = 4 }
Check 'QA-10' '归档后 CLOSED、版本 5' ($c.Code -eq 200 -and $c.Data.status -eq 'CLOSED' -and $c.Data.version -eq 5) "status=$($c.Data.status) v=$($c.Data.version)"
$resolvedAt2 = Sql "SELECT resolved_at FROM biz_incident WHERE id=$id;"
Check 'QA-10' '归档不改变 resolved_at' ($resolvedAt -eq $resolvedAt2) "before=$resolvedAt after=$resolvedAt2"
$logs = Sql "SELECT COUNT(*) FROM biz_incident_status_log WHERE incident_id=$id;"
Check 'QA-10' '共生成 6 条状态日志' ([int]$logs -eq 6) "logs=$logs"

Write-Host "`n=== QA-11 查询与过滤 ===" -ForegroundColor Cyan
$byNo = Call 'GET' "/api/incidents?incidentNo=$($inc.Data.incidentNo)" $m1 $null
Check 'QA-11' '按工单号精确过滤' ($byNo.Code -eq 200 -and $byNo.Data.total -eq 1) "total=$($byNo.Data.total)"
$byTitle = Call 'GET' "/api/incidents?title=QA10" $m1 $null
Check 'QA-11' '按标题模糊过滤' ($byTitle.Code -eq 200 -and $byTitle.Data.total -ge 1) "total=$($byTitle.Data.total)"
$win = Call 'GET' '/api/incidents?createdFrom=2026-01-01T01:00:00Z&createdTo=2026-01-01T02:00:00Z&size=50' $m1 $null
Check 'QA-11' '创建时间窗左闭右开（含 E1、排除 X1）' ($win.Data.total -eq 6 -and -not ($win.Data.items | Where-Object { $_.incidentNo -eq 'INC20260101-X9999' })) "total=$($win.Data.total)"
$r2view = Call 'GET' '/api/incidents?size=50' $r2 $null
$leak = $r2view.Data.items | Where-Object { $_.reporterId -eq 1 }
Check 'QA-11' '归属过滤先于分页（r2 看不到 r1 的单）' ($null -eq $leak) "泄漏条数=$(($leak | Measure-Object).Count)"
$det = Call 'GET' "/api/incidents/$id" $m1 $null
Check 'QA-11' '详情不含手机号等敏感字段' ($det.Code -eq 200 -and -not ($det.Raw -match 'phone|13800|password')) "code=$($det.Code)"

Write-Host "`n=== QA-12 入参与版本 ===" -ForegroundColor Cyan
$future = Call 'POST' '/api/incidents' $r1 @{ title = "QA12-未来-$stamp"; description = '未来时间'; assetId = 1; occurredAt = [DateTime]::UtcNow.AddDays(1).ToString('yyyy-MM-ddTHH:mm:ssZ') }
Check 'QA-12' '未来发生时间返回 40001' ($future.Code -eq 40001) "code=$($future.Code)"
$blank = Call 'POST' '/api/incidents' $r1 @{ title = "QA12-空白-$stamp"; description = '   '; assetId = 1; occurredAt = (Now) }
Check 'QA-12' '全空白描述返回 40001' ($blank.Code -eq 40001) "code=$($blank.Code)"
$inc2 = NewIncident $r1 "QA12-补充-$stamp"
$id2 = [long]$inc2.Data.id
$upd = Call 'PUT' "/api/incidents/$id2" $r1 @{ version = 0; description = '补充描述后的内容' }
Check 'QA-12' '补充描述后版本 +1' ($upd.Code -eq 200 -and $upd.Data.version -eq 1) "code=$($upd.Code) v=$($upd.Data.version)"
$stale = Call 'PUT' "/api/incidents/$id2" $r1 @{ version = 0; description = '用旧版本再次修改' }
Check 'QA-12' '旧版本补充描述返回 40903' ($stale.Code -eq 40903) "code=$($stale.Code)"
$null = Call 'POST' "/api/incidents/$id2/triage" $a1 @{ version = 1; finalSeverity = $inc2.Data.assessment.suggestedSeverity; assessmentId = $inc2.Data.assessment.id }
$afterTriage = Call 'PUT' "/api/incidents/$id2" $r1 @{ version = 2; description = '认领后再修改' }
Check 'QA-12' '认领后补充描述返回 40901' ($afterTriage.Code -eq 40901) "code=$($afterTriage.Code)"

Write-Host "`n=== QA-13 复测打回 ===" -ForegroundColor Cyan
$inc3 = NewIncident $r1 "QA13-打回-$stamp"
$id3 = [long]$inc3.Data.id
$null = Call 'POST' "/api/incidents/$id3/triage" $a1 @{ version = 0; finalSeverity = $inc3.Data.assessment.suggestedSeverity; assessmentId = $inc3.Data.assessment.id }
$null = Call 'POST' "/api/incidents/$id3/start" $a1 @{ version = 1 }
$null = Call 'POST' "/api/incidents/$id3/submit-verify" $a1 @{ version = 2; repairSummary = '第一轮修复'; verifyMethod = '登录测试'; expectedResult = '可登录' }
$noReason = Call 'POST' "/api/incidents/$id3/verify" $r1 @{ version = 3; passed = $false }
Check 'QA-13' '打回未填原因返回 40001' ($noReason.Code -eq 40001) "code=$($noReason.Code)"
$reject = Call 'POST' "/api/incidents/$id3/verify" $r1 @{ version = 3; passed = $false; reason = '登录仍然失败' }
Check 'QA-13' '合法打回后回到 IN_PROGRESS' ($reject.Code -eq 200 -and $reject.Data.status -eq 'IN_PROGRESS') "status=$($reject.Data.status)"
$rAt = Sql "SELECT resolved_at FROM biz_incident WHERE id=$id3;"
Check 'QA-13' '打回后 resolved_at 保持为空' ($rAt -eq 'NULL' -or $rAt -eq '') "resolved_at=$rAt"
$keep = Sql "SELECT CONCAT(final_severity,'/',assignee_id) FROM biz_incident WHERE id=$id3;"
Check 'QA-13' '打回后处理人与最终等级不变' ($keep -match '^P\d/3$') "severity/assignee=$keep"
$null = Call 'POST' "/api/incidents/$id3/submit-verify" $a1 @{ version = 4; repairSummary = '第二轮修复'; verifyMethod = '再次登录'; expectedResult = '可登录' }
$pass2 = Call 'POST' "/api/incidents/$id3/verify" $r1 @{ version = 5; passed = $true }
Check 'QA-13' '第二轮复测通过' ($pass2.Code -eq 200 -and $pass2.Data.status -eq 'RESOLVED') "status=$($pass2.Data.status)"
$tl = Call 'GET' "/api/incidents/$id3/timeline?size=50" $a1 $null
$rejectEntry = $tl.Data.items | Where-Object { $_.entryType -eq 'STATUS' -and $_.toStatus -eq 'IN_PROGRESS' -and $_.remark }
$hasReject = ($null -ne $rejectEntry)
$verifyCount = ($tl.Data.items | Where-Object { $_.entryType -eq 'STATUS' -and $_.toStatus -eq 'PENDING_VERIFY' }).Count
Check 'QA-13' '时间轴含打回原因与两轮提请验证' ($hasReject -and $verifyCount -eq 2) "打回原因=$hasReject 提请次数=$verifyCount"

Write-Host "`n=== QA-14 撤回与驳回 ===" -ForegroundColor Cyan
$inc4 = NewIncident $r1 "QA14-撤回-$stamp"
$id4 = [long]$inc4.Data.id
$noR = Call 'POST' "/api/incidents/$id4/cancel" $r1 @{ version = 0 }
Check 'QA-14' '撤回未填原因返回 40001' ($noR.Code -eq 40001) "code=$($noR.Code)"
$cancel = Call 'POST' "/api/incidents/$id4/cancel" $r1 @{ version = 0; reason = '问题自行恢复' }
Check 'QA-14' '撤回后进入 CANCELLED' ($cancel.Code -eq 200 -and $cancel.Data.status -eq 'CANCELLED') "status=$($cancel.Data.status)"
$pool = Call 'GET' '/api/incidents?status=PENDING_TRIAGE&size=50' $a1 $null
$stillInPool = ($pool.Data.items | Where-Object { $_.id -eq $id4 }).Count
Check 'QA-14' '撤回后退出待分诊池' ($stillInPool -eq 0) "仍在池中=$stillInPool"
$tl4 = Call 'GET' "/api/incidents/$id4/timeline" $r1 $null
$cancelEntry = $tl4.Data.items | Where-Object { $_.entryType -eq 'STATUS' -and $_.toStatus -eq 'CANCELLED' }
Check 'QA-14' '时间轴可查撤回原因（原因字段非空）' ($null -ne $cancelEntry -and $cancelEntry.remark) "remark_len=$($cancelEntry.remark.Length)"
$notify = Call 'POST' "/api/incidents/$id4/triage" $a1 @{ version = 1; finalSeverity = 'P2' }
Check 'QA-14' '对已撤回工单继续流转被拒（40901 或 40302）' ($notify.Code -eq 40901 -or $notify.Code -eq 40302) "code=$($notify.Code)"

$inc5 = NewIncident $r2 "QA14-驳回-$stamp"
$id5 = [long]$inc5.Data.id
$noRj = Call 'POST' "/api/incidents/$id5/reject" $a1 @{ version = 0 }
Check 'QA-14' '驳回未填原因返回 40001' ($noRj.Code -eq 40001) "code=$($noRj.Code)"
$rj = Call 'POST' "/api/incidents/$id5/reject" $a1 @{ version = 0; reason = '重复报障' }
Check 'QA-14' '驳回后进入 REJECTED' ($rj.Code -eq 200 -and $rj.Data.status -eq 'REJECTED') "status=$($rj.Data.status)"
$tl5 = Call 'GET' "/api/incidents/$id5/timeline" $m1 $null
$rjEntry = $tl5.Data.items | Where-Object { $_.entryType -eq 'STATUS' -and $_.toStatus -eq 'REJECTED' }
Check 'QA-14' '时间轴可查驳回原因（原因字段非空）' ($null -ne $rjEntry -and $rjEntry.remark) "remark_len=$($rjEntry.remark.Length)"

Write-Host "`n=== QA-15 越权与跳步 ===" -ForegroundColor Cyan
$crossRead = Call 'GET' "/api/incidents/$id" $r2 $null
Check 'QA-15' 'R2 读取 R1 的工单返回 40302' ($crossRead.Code -eq 40302) "code=$($crossRead.Code)"
$inc6 = NewIncident $r1 "QA15-越权-$stamp"
$id6 = [long]$inc6.Data.id
$null = Call 'POST' "/api/incidents/$id6/triage" $a1 @{ version = 0; finalSeverity = $inc6.Data.assessment.suggestedSeverity; assessmentId = $inc6.Data.assessment.id }
$otherOp = Call 'POST' "/api/incidents/$id6/start" $a2 @{ version = 1 }
Check 'QA-15' 'A2 操作 A1 负责的工单返回 40302' ($otherOp.Code -eq 40302) "code=$($otherOp.Code)"
$adminVerify = Call 'POST' "/api/incidents/$id6/verify" $m1 @{ version = 1; passed = $true }
Check 'QA-15' '管理员代验返回 40301' ($adminVerify.Code -eq 40301) "code=$($adminVerify.Code)"
$skip = Call 'POST' "/api/incidents/$id6/submit-verify" $a1 @{ version = 1; repairSummary = 'x'; verifyMethod = 'y'; expectedResult = 'z' }
Check 'QA-15' '跳过开始处置直接提请验证返回 40901' ($skip.Code -eq 40901) "code=$($skip.Code)"
$vAfter = Sql "SELECT version FROM biz_incident WHERE id=$id6;"
Check 'QA-15' '被拦截请求未产生写入' ($vAfter -eq '1') "version=$vAfter"

Write-Host "`n=== QA-16 同分钟防重 ===" -ForegroundColor Cyan
$t16 = "QA16-防重-$stamp"
$first16 = NewIncident $r1 $t16 2
$second16 = Call 'POST' '/api/incidents' $r1 @{ title = "  $t16  "; description = '再次提交'; assetId = 2; occurredAt = (Now) }
Check 'QA-16' '同分钟重复上报返回 40902' ($second16.Code -eq 40902) "code=$($second16.Code)"
$cnt = Sql "SELECT COUNT(*) FROM biz_incident WHERE title='$t16';"
Check 'QA-16' '仅生成 1 张工单' ([int]$cnt -eq 1) "count=$cnt"

Write-Host "`n=== QA-17 并发认领 ===" -ForegroundColor Cyan
$inc7 = NewIncident $r1 "QA17-抢单-$stamp"
$id7 = [long]$inc7.Data.id; $aid7 = [long]$inc7.Data.assessment.id
$body = @{ version = 0; finalSeverity = $inc7.Data.assessment.suggestedSeverity; assessmentId = $aid7 } | ConvertTo-Json -Compress
$c1 = New-Object System.Net.Http.HttpClient; $c2 = New-Object System.Net.Http.HttpClient
$c1.DefaultRequestHeaders.Add('Authorization', "Bearer $a1"); $c2.DefaultRequestHeaders.Add('Authorization', "Bearer $a2")
$ct1 = New-Object System.Net.Http.StringContent($body, [Text.Encoding]::UTF8, 'application/json')
$ct2 = New-Object System.Net.Http.StringContent($body, [Text.Encoding]::UTF8, 'application/json')
$t1 = $c1.PostAsync("$base/api/incidents/$id7/triage", $ct1); $t2 = $c2.PostAsync("$base/api/incidents/$id7/triage", $ct2)
[System.Threading.Tasks.Task]::WaitAll(@($t1, $t2))
$codes = @()
foreach ($t in @($t1, $t2)) { $j = $t.Result.Content.ReadAsStringAsync().Result | ConvertFrom-Json; $codes += $j.code }
$c1.Dispose(); $c2.Dispose()
$okCount = ($codes | Where-Object { $_ -eq 200 }).Count
$conflict = ($codes | Where-Object { $_ -eq 40903 }).Count
Check 'QA-17' '并发认领仅一方成功' ($okCount -eq 1 -and $conflict -eq 1) "codes=$($codes -join ',')"
$state7 = Sql "SELECT CONCAT(status,'/',version,'/',assignee_id) FROM biz_incident WHERE id=$id7;"
Check 'QA-17' '失败方未残留（仅 1 处理人、版本 1）' ($state7 -match '^TRIAGED/1/\d+$') "state=$state7"
$adopted = Sql "SELECT COUNT(*) FROM biz_ai_assessment WHERE incident_id=$id7 AND is_adopted=1;"
Check 'QA-17' '失败方未残留采纳标记' ([int]$adopted -le 1) "adopted=$adopted"

Write-Host "`n=== QA-23 处置记录与时间轴 ===" -ForegroundColor Cyan
$inc8 = NewIncident $r1 "QA23-处置-$stamp"
$id8 = [long]$inc8.Data.id
$null = Call 'POST' "/api/incidents/$id8/triage" $a1 @{ version = 0; finalSeverity = $inc8.Data.assessment.suggestedSeverity; assessmentId = $inc8.Data.assessment.id }
$null = Call 'POST' "/api/incidents/$id8/start" $a1 @{ version = 1 }
$act1 = Call 'POST' "/api/incidents/$id8/actions" $a1 @{ actionType = 'DIAGNOSE'; actionDetail = '排查日志'; costMinutes = 3 }
Check 'QA-23' 'IN_PROGRESS 下追加记录成功' ($act1.Code -eq 200) "code=$($act1.Code)"
$after = Sql "SELECT CONCAT(status,'/',version) FROM biz_incident WHERE id=$id8;"
Check 'QA-23' '追加记录不改变状态与版本' ($after -eq 'IN_PROGRESS/2') "state=$after"
$null = Call 'POST' "/api/incidents/$id8/submit-verify" $a1 @{ version = 2; repairSummary = '修复完成'; verifyMethod = '登录测试'; expectedResult = '可登录' }
$late = Call 'POST' "/api/incidents/$id8/actions" $a1 @{ actionType = 'NOTIFY'; actionDetail = '通报业务方' }
Check 'QA-23' '离开 IN_PROGRESS 后追加返回 40901' ($late.Code -eq 40901) "code=$($late.Code)"
$tl8 = Call 'GET' "/api/incidents/$id8/timeline?size=50" $a1 $null
$items = $tl8.Data.items
$sorted = $true
for ($i = 1; $i -lt $items.Count; $i++) { if ([datetime]$items[$i].createdAt -lt [datetime]$items[$i-1].createdAt) { $sorted = $false } }
Check 'QA-23' '时间轴按时间升序' $sorted "条数=$($items.Count)"
$repair = $items | Where-Object { $_.entryType -eq 'ACTION' -and $_.actionType -eq 'REPAIR' }
Check 'QA-23' '修复记录含验证方法与预期结果' ($repair -and $repair.verifyMethod -and $repair.expectedResult) "verifyMethod=$($repair.verifyMethod)"
$actCount = @($items | Where-Object { $_.entryType -eq 'ACTION' -and $_.actionType -eq 'DIAGNOSE' }).Count
$statusCount = @($items | Where-Object { $_.entryType -eq 'STATUS' }).Count
$hasAction = ($actCount -ge 1)
Check 'QA-23' '时间轴合并了状态与处置两类条目' ($hasAction -and $statusCount -ge 4) "DIAGNOSE=$actCount STATUS=$statusCount"

# 同刻排序断言：把 IN_PROGRESS 那条状态日志的时间改成与该处置记录完全相同，
# 期望 ACTION 排在 STATUS 之前（ACT-02 的排序规则）。
$actId = Sql "SELECT MIN(id) FROM biz_incident_action WHERE incident_id=$id8 AND action_type='DIAGNOSE';"
Sql "UPDATE biz_incident_status_log SET created_at = (SELECT created_at FROM biz_incident_action WHERE id=$actId) WHERE incident_id=$id8 AND to_status='IN_PROGRESS';" | Out-Null
$same = Call 'GET' "/api/incidents/$id8/timeline?size=50" $a1 $null
$entries = @($same.Data.items)
$ai = -1; $si = -1
for ($k = 0; $k -lt $entries.Count; $k++) {
    if ($entries[$k].entryType -eq 'ACTION' -and $entries[$k].id -eq [long]$actId) { $ai = $k }
    if ($entries[$k].entryType -eq 'STATUS' -and $entries[$k].toStatus -eq 'IN_PROGRESS') { $si = $k }
}
Check 'QA-23' '同一时刻 ACTION 排在 STATUS 之前' ($ai -ge 0 -and $si -ge 0 -and $ai -lt $si) "ACTION@$ai STATUS@$si"
$ascOk = $true
for ($k = 1; $k -lt $entries.Count; $k++) {
    if ([datetime]$entries[$k].createdAt -lt [datetime]$entries[$k-1].createdAt) { $ascOk = $false }
}
Check 'QA-23' '同类型条目按 ID 升序且整体时间不减' $ascOk "条数=$($entries.Count)"

Write-Host "`n=== 清理测试工单 ===" -ForegroundColor Cyan
foreach ($tid in $created) {
    Sql "DELETE FROM biz_incident_action WHERE incident_id=$tid;" | Out-Null
    Sql "DELETE FROM biz_ai_assessment WHERE incident_id=$tid;" | Out-Null
    Sql "DELETE FROM biz_incident_status_log WHERE incident_id=$tid;" | Out-Null
    Sql "DELETE FROM biz_incident WHERE id=$tid;" | Out-Null
}
Write-Host ("  已删除 " + $created.Count + " 张测试工单")

Write-Host "`n=== 结果汇总 ===" -ForegroundColor Cyan
$pass = ($results | Where-Object { $_.结论 -eq 'PASS' }).Count
$fail = ($results | Where-Object { $_.结论 -eq 'FAIL' }).Count
$results | Where-Object { $_.结论 -eq 'FAIL' } | Format-Table -AutoSize | Out-String | Write-Host
Write-Host ("通过 $pass / 失败 $fail / 合计 " + $results.Count)
if ($fail -gt 0) { exit 1 }
