// 在项目根目录运行 node scripts/qa-a.mjs，使用全新临时 MySQL 和已构建的 JAR。
import assert from 'node:assert/strict'
import { spawn, execFileSync } from 'node:child_process'
import { readFileSync, mkdtempSync, openSync } from 'node:fs'
import { randomBytes } from 'node:crypto'
import { resolve, join } from 'node:path'
import { setTimeout as wait } from 'node:timers/promises'

import { testStats } from './qa-stats.mjs'
import { startModel, testAssessment } from './qa-ai.mjs'
const model = await startModel()
const dir = mkdtempSync(resolve('target/qa-'))
const engine = {'--docker':'docker','--wslc':'wslc'}[process.argv[2]]
const password = engine ? randomBytes(24).toString('hex') : ''
const containerEnv = {...process.env, MYSQL_ROOT_PASSWORD:password}
let container
const bin = name => join(process.argv[2] || process.env.MYSQL_BIN || '', name)
const dbPort = 33872, port = 19327
const args = ['--no-defaults','--datadir='+join(dir,'data'),'--tmpdir='+dir,
    '--secure-file-priv=NULL','--port='+dbPort,'--bind-address=127.0.0.1','--innodb-redo-log-capacity=16M','--mysqlx=OFF','--console']
const sql = input => engine ? execFileSync(engine,
    ['exec','-i',container,'sh','-c','MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql "$@"','mysql','-h127.0.0.1','-uroot','--default-character-set=utf8mb4','-N','-B'],
    {input,encoding:'utf8',env:containerEnv,stdio:['pipe','pipe','pipe']}).trim() : execFileSync(bin('mysql'),['--no-defaults','--connect-timeout=1','-h127.0.0.1','-P'+dbPort,'-uroot',
    '--default-character-set=utf8mb4','-N','-B'],{input,encoding:'utf8',stdio:['pipe','pipe','pipe']}).trim()
const query = sqlText => sql('USE qa;\n'+sqlText)
const file = name => readFileSync('sql/'+name+'.sql','utf8')
const fd = openSync(join(dir,'server.log'),'a')
const options = {stdio:['ignore',fd,fd],windowsHide:true}
let db, app
async function ready(child, check) {
    for (let i=0; i<120; ++i) {
        if (child && child.exitCode !== null) throw Error('启动失败，请检查 '+dir)
        try { if (await check()) return } catch { /* 等待进程就绪 */ }
        await wait(500)
    }
    throw Error('启动超时 '+dir)
}
async function boot() {
    if (engine) {
        if (!container) {
            container = execFileSync(engine,['create','-e','MYSQL_ROOT_PASSWORD',
                '-p','127.0.0.1:'+dbPort+':3306',process.env.QA_IMAGE || 'mysql:8.0.46'],
                {encoding:'utf8',env:containerEnv}).trim()
        }
        execFileSync(engine,['start',container])
        await ready(null,()=>sql('SELECT VERSION()').startsWith('8.0.46'))
        return
    }
    db = spawn(bin('mysqld'),args,options)
    await wait(2200)
    await ready(db,()=>{
        const actual=sql("SELECT REPLACE(@@datadir,CHAR(92),'/')")
        return resolve(actual)===resolve(dir,'data')
    })
}
async function stop() {
    if (engine) return execFileSync(engine,['stop',container])
    const done = new Promise(resolve=>db.once('exit',resolve))
    sql('SHUTDOWN')
    await done
}
let seq = 0
async function call(method, path, token, data, code=200) {
    const id = 'qa-a-'+(++seq)
    const headers = {'X-Request-Id':id,'Content-Type':'application/json'}
    if (token) headers.Authorization = 'Bearer '+token
    const response = await fetch('http://127.0.0.1:'+port+'/api/'+path,{
        method,headers,body:JSON.stringify(data),signal:AbortSignal.timeout(path==='health' ? 60000 : 12000)})
    const result = await response.json()
    console.log(id,method,path,response.status,result.code)
    assert.equal(result.requestId,id)
    if (Array.isArray(code)) {
        assert(code.includes(result.code))
        assert.equal(response.status,result.code===200 ? 200 : Math.floor(result.code/100))
        return result.code
    }
    assert.equal(result.code,code,path)
    assert.equal(response.status,code===200?200:Math.floor(code/100))
    assert(!/password|\$2[aby]\$|beforeJson|afterJson/i.test(JSON.stringify(result.data)))
    return result.data
}
const get = (path,token,code)=>call('GET',path,token,undefined,code)
const put = (path,token,data,code)=>call('PUT',path,token,data,code)
const post = (path,token,data,code)=>call('POST',path,token,data,code)
const demo = file('seed').match(/统一演示口令.*：([^\s]+)/)[1]
const login = async (username,password=demo,code)=> (await post('auth/login',null,{username,password},code))?.accessToken
const count = ()=>Number(query('SELECT COUNT(*) FROM sys_admin_audit_log'))
async function testConfigurationAndDiscussion() {
    const admin = await login('m1')
    const users = await get('users?role=ADMIN&status=1&page=1&size=1',admin)
    assert.equal(users.total,2)
    assert.equal(users.items[0].role,'ADMIN')
    const rules = await get('local-rules',admin)
    rules.assetScores[0].score = (rules.assetScores[0].score+1)%101
    const saved = await put('local-rules',admin,rules)
    assert.deepEqual(saved,rules)
    assert.deepEqual(await get('local-rules',admin),rules)

    assert.equal(query("SELECT COUNT(*) FROM sys_admin_audit_log WHERE target_type='LOCAL_RULE'"),'1')
    const key = randomBytes(24).toString('hex')
    const config = {enabled:false,apiKey:key,modelName:'qa-disabled',temperature:0.4,
        connectTimeoutMs:1000,readTimeoutMs:3000,systemPrompt:'仅本地测试'}
    const view = await put('llm-config',admin,config)
    assert.equal(view.apiKeyConfigured,true)
    assert.equal(view.maxTokens,null)
    assert.equal(view.source,'DATABASE')
    assert.deepEqual(await get('llm-config',admin),view)
    assert(query('SELECT api_key FROM biz_llm_config WHERE id=1').startsWith('enc:v1:'))
    assert.equal(query("SELECT COUNT(*) FROM sys_admin_audit_log WHERE target_type='LLM_CONFIG'"),'1')
    assert(!query('SELECT before_json,after_json FROM sys_admin_audit_log').includes(key))

    const id = query("SELECT id FROM biz_incident WHERE incident_no='INC-DEMO-E06'")
    const path = 'incidents/'+id+'/ai-discussions'
    const snapshot = query('SELECT * FROM biz_incident WHERE id='+id)
    const history = await get(path,admin)
    for (const generateAssessment of [false,true]) {
        const exchange = await post(path,admin,{message:'核实影响范围',generateAssessment})
        const {userMessage,assistantMessage,assessment} = exchange
        assert(userMessage.id>0 && assistantMessage.id>userMessage.id)
        assert.equal(Boolean(assessment),generateAssessment)
        assert.equal(assistantMessage.assessmentId,assessment?.id ?? null)
        history.push(userMessage,assistantMessage)
        assert.deepEqual(await get(path,admin),history)
    }
    assert.equal(query('SELECT * FROM biz_incident WHERE id='+id),snapshot)
}

async function test() {
    assert.equal((await get('health')).status,'UP')
    await stop()
    assert.equal((await get('health',null,50301)).status,'DOWN')
    await boot()
    await wait(2500)
    assert.equal((await get('health')).status,'UP')
    const user = {username:' Test_A ',password:demo,realName:' 测试 '}
    const u = await post('auth/register',null,user)
    assert.equal(u.role,'REPORTER')
    assert.equal(u.username,'test_a')
    assert.equal(query('SELECT LEFT(password_hash,2) FROM sys_user WHERE id='+u.id),'$2')
    await post('auth/register',null,{...user,username:'test_a'},40904)
    await post('auth/register',null,{...user,role:'ADMIN'},40001)
    await post('auth/register',null,{...user,password:'密'.repeat(25)},40001)
    const t = await login(u.username)
    assert.equal((await get('auth/profile',t)).id,u.id)
    await login(u.username,'incorrect',40101)
    await get('auth/profile',null,40101)
    await get('auth/profile','invalid',40101)
    const newPassword = demo+' '
    await put('auth/password',t,{oldPassword:'incorrect',newPassword},40001)
    await put('auth/password',t,{oldPassword:demo,newPassword})
    await get('auth/profile',t,40101)
    await login(u.username,demo,40101)
    const fresh = await login(u.username,newPassword)
    const m = await login('m1'), m2 = await login('m2')
    assert.equal((await get('incidents',m)).total,12)
    const admin = (await get('auth/profile',m)).id
    const other = (await get('auth/profile',m2)).id
    const role = 'users/'+u.id+'/role', status = 'users/'+u.id+'/status'
    await get('users',fresh,40301)
    assert.equal((await get('users?username=test&role=REPORTER&status=1&page=2&size=1',m)).total,1)
    await put(role,m,{role:'ANALYST'})
    const roleRequest = seq
    assert.equal((await get('auth/profile',fresh)).role,'ANALYST')
    await put(status,m,{status:0})
    await login(u.username,newPassword,40101)
    await get('auth/profile',fresh,40101)
    await put(status,m,{status:1})
    await get('auth/profile',fresh,40101)
    assert.equal(count(),3)
    assert.equal(query("SELECT JSON_UNQUOTE(before_json->'$.role'),JSON_UNQUOTE(after_json->'$.role') FROM sys_admin_audit_log WHERE request_id='qa-a-"+roleRequest+"'"),'REPORTER\tANALYST')
    assert.equal(query("SELECT COUNT(*) FROM sys_admin_audit_log WHERE operator_id="+admin+" AND target_type='USER' AND target_id="+u.id+" AND created_at IS NOT NULL AND JSON_LENGTH(after_json)=1 AND JSON_LENGTH(before_json)=1"),'3')
    const r = await login('r1')
    const input = {assetCode:'TEST-A',assetName:'测试资产',category:'网络',criticality:3,slaResponseMin:10}
    await post('assets',r,input,40301)
    const asset = await post('assets',m,input)
    const assetPath = 'assets/'+asset.id
    assert.equal(query("SELECT COUNT(*) FROM sys_admin_audit_log WHERE action='CREATE' AND before_json IS NULL AND target_id="+asset.id),'1')
    await post('assets',m,input,40904)
    assert.equal((await get(assetPath,r)).assetCode,input.assetCode)
    await put(assetPath,m,{assetCode:'new'},40001)
    await put(assetPath,m,{status:0})
    await put(assetPath,m,{status:0})
    assert.equal(count(),5)
    await get(assetPath,r,40401)
    assert.equal((await get('assets?keyword=TEST-A&status=0',r)).total,0)
    assert.equal((await get('assets?keyword=TEST-A&status=0',m)).total,1)
    const history = () => query('SELECT id,reference_assessment_id,ai_severity,impact_score,final_severity FROM biz_incident ORDER BY id')
    const original = history()
    const rules = await get('severity-rules',r)
    assert.deepEqual(rules.map(x=>x.severityCode),['P0','P1','P2','P3'])
    const rule = 'severity-rules/'+rules[0].id
    await put(rule,m,{severityName:'严重'})
    const bands = rules.map(({severityCode,scoreMin,scoreMax})=>({severityCode,scoreMin,scoreMax}))
    await put(rule,m,{scoreBands:bands.slice(1)},40001)
    for(const scoreMin of [84,86]) await put(rule,m,{scoreBands:[{...bands[0],scoreMin},...bands.slice(1)]},40001)
    const changed = structuredClone(bands)
    changed[0].scoreMin=86
    changed[1].scoreMax=85
    await put(rule,m,{scoreBands:changed})
    assert.equal(query("SELECT COUNT(*) FROM sys_admin_audit_log WHERE request_id='qa-a-"+seq+"' AND target_type='SEVERITY_RULE'"),'2')
    assert.equal(count(),8)
    assert.equal(history(),original)
    const snapshot = ()=>query('SELECT id,role,status,token_version,updated_at FROM sys_user ORDER BY id; SELECT * FROM biz_asset ORDER BY id; SELECT * FROM biz_severity_rule ORDER BY id; SELECT id,reference_assessment_id,ai_severity,impact_score FROM biz_incident ORDER BY id; SELECT * FROM sys_admin_audit_log ORDER BY id')
    const before = snapshot()
    // 规则故障仅命中第二档，第一档业务和审计都应回滚。
    query("CREATE TRIGGER qa_fail BEFORE INSERT ON sys_admin_audit_log FOR EACH ROW SET NEW.target_id=IF(NEW.target_type='SEVERITY_RULE' AND NEW.target_id<>"+rules[1].id+",NEW.target_id,NULL)")
    await put(role,m,{role:'REPORTER'},50000)
    await put(status,m,{status:0},50000)
    await post('assets',m,{...input,assetCode:'FAIL'},50000)
    await put(assetPath,m,{status:1},50000)
    await put(rule,m,{scoreBands:bands},50000)
    assert(snapshot()===before,'审计故障后数据库发生变化')
    query('DROP TRIGGER qa_fail')
    // QA-06 每轮从同一隔离夹具起跑，交替发起顺序，按实际响应核对胜负。
    const rounds = 30
    const wins = [0,0]
    const initial = count()
    const disable = () => put('users/'+admin+'/status',m,{status:0},[200,40905])
    const demote = () => put('users/'+other+'/role',m2,{role:'REPORTER'},[200,40905])
    let remaining
    for (let i=0; i<rounds; i++) {
        if (i) query("UPDATE sys_user SET role='ADMIN',status=1,token_version=0 WHERE id IN ("+admin+","+other+")")
        const first = seq+1
        const calls = i%2 ? [demote,disable] : [disable,demote]
        const result = await Promise.all(calls.map(run=>run()))
        assert.deepEqual([...result].sort(),[200,40905])
        const index = result.indexOf(200)
        const disabled = calls[index]===disable
        wins[disabled?0:1]++
        const changed = disabled ? admin : other
        remaining = disabled ? other : admin
        const state = query(
            "SELECT id FROM sys_user WHERE role='ADMIN' AND status=1;"+
            "SELECT role,status,token_version FROM sys_user WHERE id="+remaining+";"+
            "SELECT role,status,token_version FROM sys_user WHERE id="+changed+";"+
            "SELECT COUNT(*) FROM sys_admin_audit_log;"+
            "SELECT operator_id,target_id,request_id FROM sys_admin_audit_log WHERE target_type='USER' AND action='UPDATE' ORDER BY id DESC LIMIT 1")
        assert.deepEqual(state.split(/\r?\n/),[
            String(remaining),'ADMIN\t1\t0',disabled?'ADMIN\t0\t1':'REPORTER\t1\t0',
            String(initial+i+1),[changed,changed,'qa-a-'+(first+index)].join('\t')
        ])
    }
    console.log('QA-06 m1/m2',wins)
    assert(wins.every(n=>n>0))
    const survivor = remaining===admin?m:m2
    await put('users/'+remaining+'/status',survivor,{status:0},40905)
    await put('users/'+remaining+'/role',survivor,{role:'REPORTER'},40905)
    assert.equal(count(),initial+rounds)
    console.log('PASS',seq,'requests')
}

try {
    if (!engine) execFileSync(bin('mysqld'),[...args,'--initialize-insecure'],options)
    await boot()
    sql('CREATE DATABASE qa;')
    query(file('schema')+'\n'+file('seed'))
    assert.equal(query('SELECT COUNT(*) FROM biz_incident'),'12')
    assert.equal(query('SELECT COUNT(*) FROM sys_admin_audit_log'),'0')
    query(file('seed'))
    assert.equal(query('SELECT COUNT(*) FROM biz_incident'),'12')
    assert.equal(query("SELECT COUNT(*),ROUND(AVG(a.latency_ms)) FROM biz_ai_assessment a JOIN biz_incident i ON a.incident_id=i.id WHERE i.created_at >= '2026-01-01 01:00:00' AND i.created_at < '2026-01-01 02:00:00'"),'7\t400')
    app = spawn('java',['-Djava.io.tmpdir='+dir,'-jar','target/incident-triage-hub.jar','--server.address=127.0.0.1',
        '--server.port='+port,'--spring.profiles.active=dev',
        '--spring.datasource.url=jdbc:mysql://127.0.0.1:'+dbPort+'/qa?serverTimezone=UTC&allowPublicKeyRetrieval=true&useSSL=false',
        '--spring.datasource.username=root'],
        {...options,env:{...process.env,DB_PASSWORD:password,...model.env,JWT_SECRET:randomBytes(32).toString('base64')}})
    await ready(app,async()=> (await fetch('http://127.0.0.1:'+port+'/api/health')).ok)
    const { testIncidents } = await import('./qa-incidents.mjs')
    await testStats({login,get,post,query})
    await testAssessment({login,get,put,post,query},model.state)
    await testIncidents({login,get,put,post,query})
    query(file('schema')+'\n'+file('seed'))
    await testConfigurationAndDiscussion()
    query(file('schema')+'\n'+file('seed'))
    await test()
    assert(!readFileSync(join(dir,'server.log'),'utf8').includes(demo))
} finally {
    model.stop()
    if (app?.exitCode===null) app.kill()
    if (container) execFileSync(engine,[engine==='wslc'?'remove':'rm','-f','-v',container])
    if (db?.exitCode===null && resolve(sql("SELECT REPLACE(@@datadir,CHAR(92),'/')"))===resolve(dir,'data')) await stop()
}
