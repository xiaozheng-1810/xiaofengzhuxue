const {test}=require('node:test')
const assert=require('node:assert/strict')
const fs=require('node:fs')
const ts=require('typescript')
const source=fs.readFileSync(__dirname+'/../src/components/punchWindow.ts','utf8')
const api={}
new Function('exports',ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2020}}).outputText)(api)
const at=t=>Date.parse('2026-12-28T'+t+'+08:00')
const shift={startAt:'2026-12-28T11:30:00+08:00',endAt:'2026-12-28T13:00:00+08:00',status:'PENDING'}
const state=(t,extra={})=>api.punchWindow({...shift,...extra},at(t))
test('开始前30分钟可签到，排班结束瞬间关闭',()=>{
 assert.equal(state('10:59:59').canIn,false)
 assert.equal(state('11:00:00').canIn,true)
 assert.equal(state('12:59:59').canIn,true)
 assert.equal(state('13:00:00').canIn,false)
})
test('签退晚于签到，缺签到可从开班起签退，最晚结束后60分钟',()=>{
 assert.equal(state('11:29:59').canOut,false)
 assert.equal(state('11:30:00').canOut,true)
 assert.equal(state('14:00:00').canOut,true)
 assert.equal(state('14:00:01').canOut,false)
 const checkInAt='2026-12-28T11:05:00+08:00'
 assert.equal(state('11:05:00',{checkInAt}).canOut,false)
 assert.equal(state('11:05:01',{checkInAt}).canOut,true)
 assert.equal(state('11:05:01',{checkInAt}).canIn,false)
})
test('作废和已签退记录不可重复打卡',()=>{
 for(const extra of [{status:'VOID'},{status:'VERIFIED'},{checkOutAt:shift.endAt}]) {
   assert.equal(state('12:00:00',extra).canIn,false)
   assert.equal(state('12:00:00',extra).canOut,false)
 }
})

test('仅主动获取一次定位，拒绝、超时、不可用都保留可提交的状态，成功不返回坐标',async()=>{
  for (const [code,expected] of [[1,'DENIED'],[2,'UNAVAILABLE'],[3,'TIMEOUT'],[0,'LOCATED']]){
    const local={}
    let calls=0
    const navigator={geolocation:{getCurrentPosition(success,failure){
      calls++
      if(code)failure({code})
      else success({coords:{latitude:0,longitude:0}})
    }}}
    new Function('exports','navigator',ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2020}}).outputText)(local,navigator)
    assert.equal(calls,0)
    assert.equal(await local.locateOnce(),expected)
    assert.equal(calls,1)
  }
})

test('每次新打卡使用不同 UUID，网络或服务端不确定失败保留同一请求重试',()=>{
  const local={}
  new Function('exports',ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2020}}).outputText)(local)
  const first=local.newPunchRequestId()
  const second=local.newPunchRequestId()
  assert.match(first,/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/)
  assert.notEqual(first,second)
  assert.equal(local.keepPunchAttemptForRetry(0),true)
  assert.equal(local.keepPunchAttemptForRetry(503),true)
  assert.equal(local.keepPunchAttemptForRetry(409),false)
  assert.equal(local.keepPunchAttemptForRetry(404),false)
})
