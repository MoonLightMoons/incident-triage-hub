import assert from 'node:assert/strict'

export async function testIncidents({login,get,put,post,query}) {
    const [r,a,b,m] = await Promise.all(['r1','a1','a2','m1'].map(name=>login(name)))
    const draft = title => ({title,description:'登录失败',assetId:1,occurredAt:'2026-01-01T00:00:00Z'})
    const create = title => post('incidents',r,draft(title))
    const claim = item => ({version:item.version,finalSeverity:item.aiSeverity})
    await get('incidents/0',m,40001)
    const duplicate = draft('并发防重')
    const codes = await Promise.all([1,2].map(()=>post('incidents',r,duplicate,[200,40902])))
    assert.deepEqual(codes.sort(),[200,40902])
    for (const [op,actor,end] of [['triage',b,'TRIAGED'],['cancel',r,'CANCELLED'],['reject',a,'REJECTED']]) {
        const item = await create('互斥'+op)
        const path = 'incidents/'+item.id+'/'
        const body = op==='triage' ? claim(item) : {version:0,reason:'重复上报'}
        const outcomes = await Promise.all([
            post(path+'triage',a,claim(item),[200,40903,40901,40302]),
            post(path+op,actor,body,[200,40903,40901,40302])
        ])
        assert.equal(outcomes.filter(c=>c===200).length,1)
        const status = outcomes[0]===200 ? 'TRIAGED' : end
        const claimed = Number(status==='TRIAGED')
        const state = query(`SELECT status,version,assignee_id IS NOT NULL,
            (SELECT SUM(is_adopted) FROM biz_ai_assessment WHERE incident_id=i.id),
            (SELECT COUNT(*) FROM biz_incident_status_log WHERE incident_id=i.id)
            FROM biz_incident i WHERE id=${item.id}`)
        assert.equal(state,[status,1,claimed,claimed,2].join('\t'))
    }

    const item = await create('完整流程')
    const path = 'incidents/'+item.id
    await put(path,r,{version:0,description:'补充描述'})
    await post(path+'/triage',a,{...claim(item),version:1})
    await post(path+'/start',a,{version:2})
    await post(path+'/actions',b,{actionType:'NOTIFY',actionDetail:'无权限'},40302)
    await post(path+'/actions',a,{actionType:'NOTIFY',actionDetail:'已通知'})
    const fix = {version:3,repairSummary:'已修复',verifyMethod:'登录',expectedResult:'成功'}
    const snapshot = ()=>query('SELECT * FROM biz_incident ORDER BY id; SELECT * FROM biz_ai_assessment ORDER BY id; SELECT * FROM biz_incident_action ORDER BY id; SELECT * FROM biz_incident_status_log ORDER BY id')
    const before = snapshot()
    query("CREATE TRIGGER qa_fail_log BEFORE INSERT ON biz_incident_status_log FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='qa'")
    try {
        await post('incidents',r,draft('回滚'),50000)
        await post(path+'/submit-verify',a,fix,50000)
        assert.equal(snapshot(),before)
    } finally {
        query('DROP TRIGGER qa_fail_log')
    }
    await post(path+'/submit-verify',a,fix)
    await post(path+'/verify',r,{version:4,passed:true})
    await post(path+'/close',m,{version:5})
    assert.equal((await get(path,m)).status,'CLOSED')
    const timeline = await get(path+'/timeline',r)
    assert.equal(timeline.total,8)
    assert.equal(timeline.items.filter(row=>row.entryType==='STATUS').length,6)
}
