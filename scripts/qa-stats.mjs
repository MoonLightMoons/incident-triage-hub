import assert from 'node:assert/strict'

export async function testStats({login,get,post,query}) {
    const m = await login('m1')
    const r = await login('r1')
    const window = '?createdFrom=2026-01-01T01:00:00Z&createdTo=2026-01-01T02:00:00Z'
    const empty = window.replaceAll('2026','2001')
    const endpoints = ['severity-summary','high-risk-assets','ai-adoption-rate'].map(s=>'stats/'+s)
    for (const url of endpoints) {
        await get(url,r,40301)
        await get(url, m)
        await get(url+'?createdFrom=2026-01-01T01:00:00Z',m,40001)
    }
    const report = filter => Promise.all(endpoints.map(url=>get(url+filter,m)))
    assert.deepEqual(await report(empty),[[],[],{triagedCount:0,matchedCount:0,consistencyRate:null,
        assessmentCount:0,avgLatencyMs:null}])
    const [summary,assets,rate] = await report(window)
    assert.deepEqual(summary.map(v=>[v.finalSeverity,v.status,v.count,v.avgImpactScore]),
        [['P1','CLOSED',1,70],['P2','IN_PROGRESS',1,50],['P2','RESOLVED',1,75]])
    assert.deepEqual(assets.map(v=>[v.incidentCount,v.resolvedSampleCount,v.avgRecoverySeconds]),
        [[2,2,900],[2,0,null]])
    assert(assets[0].assetId < assets[1].assetId)
    assert.deepEqual(rate,{triagedCount:3,matchedCount:2,consistencyRate:0.6667,assessmentCount:7,avgLatencyMs:400})
    const id = query("SELECT id FROM biz_incident WHERE status='IN_PROGRESS' AND created_at >= '2026-01-01 01:00:00' AND created_at < '2026-01-01 02:00:00'")
    const snapshot = ()=>query('SELECT * FROM biz_incident WHERE id='+id)
    const before = snapshot()
    const review = await post('incidents/'+id+'/ai-assess',m)
    assert.equal(review.isAdopted,false)
    assert.equal(review.suggestedSeverity,'P1')
    assert.equal(review.impactScore,75)
    assert.equal(snapshot(),before)
    // 固定模拟响应的耗时，消除调度误差。
    query('UPDATE biz_ai_assessment SET latency_ms=800 WHERE id='+review.id)
    assert.deepEqual(await report(window),[summary,assets,{...rate,assessmentCount:8,avgLatencyMs:450}])
    for (let i=0;i<6;i++) {
        const asset = await post('assets',m,{assetCode:'TOP'+i,assetName:'样例'+i,category:'系统',
            criticality:1,slaResponseMin:10})
        await post('incidents',r,{assetId:asset.id,title:'排行'+i,description:'测试',occurredAt:'2026-01-01T00:00:00Z'})
    }
    assert.equal((await get(endpoints[1],m)).length,5)
}
