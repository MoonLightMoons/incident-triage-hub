import assert from 'node:assert/strict'
import { createServer } from 'node:http'
import { setTimeout as wait } from 'node:timers/promises'

export async function startModel() {
    const state = {calls:0, mode:'ok'}
    const server = createServer(async (req,res)=>{
        state.calls++
        assert.equal(req.url,'/v1/chat/completions')
        assert.equal(req.headers.authorization,'Bearer qa-local')
        let body = ''
        for await (const data of req) body += data
        assert.equal(JSON.parse(body).model,'qa-model')
        const result = {impactScore:75,suggestedSeverity:'P1',affectedScope:'认证服务',
            rootCauseGuess:'待确认',mitigationSteps:'查看日志'}
        switch (state.mode) {
            case 'timeout': await wait(1600); break
            // 400 是不可重试的模型错误，避免 503 触发 Spring AI 指数退避。
            case 'error': res.writeHead(400); res.end('invalid request'); return
            case 'missing': delete result.affectedScope; break
            case 'range': result.impactScore=101; break
            case 'mismatch': result.suggestedSeverity='P3'; break
            case 'pause': state.started(); await state.resume; break
        }
        const content = state.mode==='invalid' ? '{' : JSON.stringify(result)
        res.setHeader('Content-Type','application/json')
        res.end(JSON.stringify({id:'qa',object:'chat.completion',created:1700000000,model:'qa-model',
            choices:[{index:0,finish_reason:'stop',message:{role:'assistant',content}}]}))
    })
    await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve))
    return {state,stop:()=>server.close(),env:{AI_BASE_URL:'http://127.0.0.1:'+server.address().port+'/v1',
        AI_API_KEY:'qa-local',AI_MODEL:'qa-model',AI_READ_TIMEOUT_MS:'1200'}}
}

export async function testAssessment({login,get,put,post,query}, state) {
    const [r,a,b,m] = await Promise.all(['r1','a1','a2','m1'].map(name=>login(name)))
    const preview = 'ai/preview-assess'
    const sample = {title:'登录故障',description:'无法访问',assetId:1}
    const counts = ()=>query('SELECT COUNT(*) FROM biz_incident; SELECT COUNT(*) FROM biz_ai_assessment; SELECT COUNT(*) FROM biz_incident_status_log')
    const before = counts()
    await post(preview,m,sample,40301)
    await post(preview,r,{...sample,title:'  '},40001)
    const calls = state.calls
    assert.equal((await post(preview,r,{...sample,description:'密码：example'})).engineType,'RULE_FALLBACK')
    assert.equal((await post(preview,r,{...sample,description:'用户 student@example.org'})).engineType,'RULE_FALLBACK')
    assert.equal(state.calls,calls)
    for (const mode of ['missing','range','mismatch','invalid','error','timeout','ok']) {
        state.mode = mode
        const start = state.calls
        const result = await post(preview,r,sample)
        // 与 ExternalModel.parseLenient 保持一致，非空回复允许补字段、校正分数或直接展示文本。
        assert.equal(result.engineType,['error','timeout'].includes(mode)?'RULE_FALLBACK':'LLM_API',mode)
        if (mode==='missing') assert.equal(result.affectedScope,'待确认')
        if (mode==='range') assert.equal(result.impactScore,100)
        if (mode==='mismatch') assert.equal(result.suggestedSeverity,'P1')
        if (mode==='invalid') assert.equal(result.mitigationSteps,'{')
        assert.equal(result.id,undefined)
        assert.equal(state.calls,start+1)
    }
    assert.equal(counts(),before)
    const body = {...sample,occurredAt:'2026-01-01T00:00:00Z'}
    const created = await post('incidents',r,body)
    assert.equal(created.assessment.engineType,'LLM_API')
    const path = 'incidents/'+created.id
    const review = path+'/ai-assess'
    await post(review,r,undefined,40301)
    const started = new Promise(resolve=>state.started=resolve)
    state.mode='pause'
    let release
    state.resume = new Promise(resolve=>release=resolve)
    const stale = post(review,a,undefined,40903)
    try {
        await Promise.race([started,stale.then(()=>assert.fail('未调用模型'))])
        await put(path,r,{version:0,description:'更新故障描述'})
    } finally {
        release()
        state.mode='ok'
    }
    await stale
    const pending = new Promise(resolve=>state.started=resolve)
    state.mode='pause'
    state.resume = new Promise(resolve=>release=resolve)
    const lostRole = post(review,b,undefined,40301)
    const analystId = (await get('auth/profile',b)).id
    try {
        await Promise.race([pending,lostRole.then(()=>assert.fail('未调用模型'))])
        await put('users/'+analystId+'/role',m,{role:'REPORTER'})
    } finally {
        release()
        state.mode='ok'
    }
    await lostRole
    await put('users/'+analystId+'/role',m,{role:'ANALYST'})
    assert.equal((await get(path,m)).assessments.total,1)
    await put('assets/1',m,{status:0})
    await post(preview,r,sample,40001)
    await post('incidents',r,{...body,title:'停用资产'},40001)
    const second = await post(review,a)
    const claim = {version:1,assessmentId:second.id,finalSeverity:'P1'}
    await post(path+'/triage',a,{...claim,assessmentId:1},40001)
    await post(path+'/triage',a,{...claim,finalSeverity:'P0'},40001)
    await post(path+'/triage',a,claim)
    await post(review,b,undefined,40302)
    assert.equal((await post(review,m)).isAdopted,false)
    const item = await get(path,m)
    assert.equal(item.version,2)
    assert.equal(item.referenceAssessmentId,second.id)
    assert.equal(item.assessments.total,3)
    assert.equal(item.assessments.items.filter(v=>v.isAdopted)[0].id,second.id)
    await put('assets/1',m,{status:1})
}
