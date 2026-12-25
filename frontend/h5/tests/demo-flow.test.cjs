const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const vm = require('node:vm')
const ts = require('typescript')

const source = fs.readFileSync(path.join(__dirname, '../../shared/src/demo.ts'), 'utf8')
const code = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText
const context = { exports: {}, Date, Error, Promise }
vm.runInNewContext(code, context)
const { demoRequest } = context.exports

async function run() {
  await assert.rejects(demoRequest('/auth/me', 'GET'), error => error.code === 'UNAUTHENTICATED')
  await assert.rejects(demoRequest('/auth/login', 'POST', { username: 'student', password: 'bad' }),
    error => error.code === 'INVALID_CREDENTIALS')
  await demoRequest('/auth/login', 'POST', { username: 'student', password: '123456' })
  assert.equal((await demoRequest('/posts', 'GET')).items[0].postId, 'demo-post')
  assert.equal((await demoRequest('/applications', 'POST', { postId: 'demo-post', shiftIds: ['demo-shift'] }))[0].code, 'OK')
  assert.equal((await demoRequest('/me/shifts', 'GET')).items[0].application.status, 'PENDING')
  await assert.rejects(demoRequest('/applications/demo-application/approve', 'POST', { decision: 'HIRE' }),
    error => error.code === 'FORBIDDEN')
  await demoRequest('/auth/logout', 'POST')
  await demoRequest('/auth/login', 'POST', { username: 'employer', password: '123456' })
  assert.equal((await demoRequest('/employer/shifts/demo-shift/applications', 'GET')).total, 1)
  await demoRequest('/applications/demo-application/approve', 'POST', { decision: 'HIRE' })
  await demoRequest('/auth/logout', 'POST')
  await demoRequest('/auth/login', 'POST', { username: 'student', password: '123456' })
  assert.equal((await demoRequest('/check-ins/matches', 'POST', { qrToken: 'LOCAL-DEMO-LOCATION', action: 'CHECK_IN' })).candidates.length, 1)
  const first = await demoRequest('/check-ins', 'POST', { action: 'CHECK_IN' })
  const again = await demoRequest('/check-ins', 'POST', { action: 'CHECK_IN' })
  assert.equal(first.recordedAt, again.recordedAt)
  await demoRequest('/check-ins', 'POST', { action: 'CHECK_OUT' })
  assert.equal((await demoRequest('/me/work-hours', 'GET')).items[0].status, 'PENDING_STUDENT')
  await demoRequest('/work-hours/demo-work/confirm', 'POST')
  assert.equal((await demoRequest('/me/work-hours/confirmed-summary', 'GET')).confirmedMinutes, 180)
  await demoRequest('/auth/logout', 'POST')
  await demoRequest('/auth/login', 'POST', { username: 'employer', password: '123456' })
  assert.equal((await demoRequest('/employer/dashboard', 'GET')).todos[0].type, 'WORK_HOURS_AUDIT')
  assert.equal((await demoRequest('/work-hours/demo-work/audit', 'POST')).status, 'LOCKED')
  assert.equal((await demoRequest('/employer/work-hours?status=PENDING_UNIT', 'GET')).total, 0)
  const login = username => demoRequest('/auth/login', 'POST', { username, password: '123456' })
  await login('student')
  const inbox = await demoRequest('/messages?unread=true', 'GET')
  const message = inbox.items.find(item => item.target.type === 'SETTLEMENT')
  const read = '/messages/' + message.messageId + '/read'
  const stamp = (await demoRequest(read, 'PATCH')).readAt
  assert.equal((await demoRequest(read, 'PATCH')).readAt, stamp)
  assert.equal((await demoRequest('/me/dashboard', 'GET')).unreadMessages, inbox.total - 1)
  const bill = await demoRequest('/settlement-statements/' + message.target.id, 'GET')
  assert.equal(bill.totals.amount, '60.00')
  assert.equal(Date.parse(bill.publication.appealDeadlineAt) - Date.parse(bill.publication.publishedAt), 72 * 3600000)
  assert.equal((await demoRequest('/me/settlements?month=2000-01', 'GET')).total, 0)
  const input = { publicationId: bill.publication.publicationId, lineId: bill.lines[0].lineId, reason: '请复核计薪分钟' }
  const appeal = await demoRequest('/appeals', 'POST', input)
  await assert.rejects(demoRequest('/appeals', 'POST', input), e => e.status === 409)
  const url = '/appeals/' + appeal.appealId + '/unit-review'
  await assert.rejects(demoRequest(url, 'POST', { opinion: '越权' }), e => e.status === 403)
  await login('employer')
  await assert.rejects(demoRequest(read, 'PATCH'), e => e.status === 404)
  assert.equal((await demoRequest('/employer/dashboard', 'GET')).todos[0].type, 'APPEAL_UNIT_REVIEW')
  await demoRequest(url, 'POST', { opinion: '已核实' })
  assert.equal((await demoRequest('/appeals?status=PENDING_UNIT', 'GET')).total, 0)
  await login('student')
  const result = (await demoRequest('/appeals?statementId=' + bill.statementId, 'GET')).items[0]
  assert.equal(result.decision, 'UPHOLD')
  assert.equal(result.unitOpinion, '已核实')
  await assert.rejects(demoRequest('/unsupported', 'POST'), error => error.code === 'DEMO_UNAVAILABLE')
  process.stdout.write('本地演示流程测试通过\n')
}
function scenario() {
  const local = { exports: {}, Date, Error, Promise }
  vm.runInNewContext(code, local)
  const get = path => local.exports.demoRequest(path, 'GET')
  const post = (path, input) => local.exports.demoRequest(path, 'POST', input)
  const login = username => post('/auth/login', { username, password: '123456' })
  return { get, post, login }
}

async function qualificationAndPlacement() {
  const { get, post, login } = scenario()
  const details = { fullName:'演示学生',studentNo:'DEMO001',collegeId:'demo-college' }
  await post('/auth/registrations/student',{...details,username:'student',password:'123456'})
  assert.equal((await login('student')).qualificationStatus,'PENDING')
  await assert.rejects(get('/me/dashboard'), e => e.code === 'QUALIFICATION_REQUIRED')
  await post('/demo/qualification',{decision:'RETURN'})
  await post('/me/qualification/resubmit',{...details,studentNo:'DEMO002'})
  const approved = await post('/demo/qualification',{decision:'APPROVE'})
  assert.equal(approved.history.length,4)
  assert.equal(approved.student.studentNo,'DEMO002')
  assert.ok(!JSON.stringify(approved).includes('123456'))
  const waiting = await post('/shifts/standby/waitlist')
  await login('employer')
  await post('/employer/shifts/standby/invitations',{applicationIds:[waiting.applicationId]})
  await login('student')
  const invite = (await get('/me/invitations')).items[0]
  await post('/invitations/'+invite.invitationId+'/respond',{decision:'ACCEPT'})
  await assert.rejects(post('/invitations/invite/respond',{decision:'ACCEPT'}))
  const leave = await post('/me/assignments/demo-assignment/leave-requests',{reason:'上课'})
  await login('employer')
  assert.equal((await get('/employer/shifts/standby/roster')).shift.remainingSeats,0)
  await post('/employer/leave-requests/'+leave.requestId+'/review',{decision:'REJECT'})
  const propose = () => post('/employer/assignments/demo-assignment/shift-change-requests',{targetShiftId:'demo-shift',reason:'调班'})
  for (const decision of ['DECLINE','ACCEPT']) {
    const change = await propose()
    await login('student')
    assert.equal((await get('/me/shifts?view=ASSIGNED')).items[0].shift.shiftId,'standby')
    await post('/shift-change-requests/'+change.requestId+'/respond',{decision})
    await login('employer')
  }
  assert.equal((await get('/employer/shifts/standby/roster')).shift.remainingSeats,1)
  assert.equal((await get('/employer/shifts/demo-shift/roster')).shift.remainingSeats,1)
  await login('student')
  const retry = await post('/me/assignments/demo-assignment/leave-requests',{reason:'考试'})
  await login('employer')
  await post('/employer/leave-requests/'+retry.requestId+'/review',{decision:'APPROVE'})
  assert.equal((await get('/employer/shifts/demo-shift/roster')).shift.remainingSeats,2)
  await login('student')
  await assert.rejects(post('/check-ins',{action:'CHECK_IN'}))
}

async function exceptions() {
  const { get, post, login } = scenario()
  await login('student')
  await post('/applications',{postId:'demo-post',shiftIds:['demo-shift']})
  await login('employer')
  await post('/applications/demo-application/approve',{decision:'HIRE'})
  await login('student')
  await post('/check-ins',{action:'CHECK_IN'})
  const missed = await post('/demo/missed-checkout')
  const submit = () => post('/me/assignments/demo-assignment/makeup-requests',{action:'CHECK_OUT',occurredAt:missed.endAt,reason:'忘记签退'})
  for (const decision of ['REJECT','APPROVE']) {
    const row = await submit()
    await assert.rejects(submit())
    await login('employer')
    await post('/employer/makeup-requests/'+row.makeupId+'/review',{decision,reason:'核对时间'})
    await login('student')
  }
  const prefix = '/work-hours/demo-work/'
  const dispute = await post(prefix+'disputes',{reason:'核对记录'})
  await assert.rejects(post(prefix+'confirm'))
  await login('employer')
  await post(prefix+'disputes/'+dispute.disputeId+'/resolve',{opinion:'已复核'})
  await login('student')
  const time = offset => new Date(Date.parse(missed.endAt)+offset*60000).toISOString()
  const extra = (a,b) => post(prefix+'extra-requests',{startAt:time(a),endAt:time(b),reason:'整理书架'})
  await assert.rejects(extra(-10,0))
  const rows = [await extra(-5,10),await extra(5,15),await extra(20,30)]
  await post(prefix+'confirm')
  await login('employer')
  await assert.rejects(post(prefix+'audit',{extraReviews:[]}))
  const extraReviews = rows.map((row,i) => ({extraId:row.extraId,decision:i===2?'REJECT':'APPROVE',reason:'核实',approvedIntervals:[row]}))
  const locked = await post(prefix+'audit',{extraReviews})
  assert.equal(locked.extraMinutes,15)
  await login('student')
  assert.equal((await get('/me/settlements')).items[0].totals.amount,'65.00')
}
Promise.all([run(),qualificationAndPlacement(),exceptions()]).then(()=>console.log('资格、候补、请假、调班、补卡、异议及额外计薪通过'))
  .catch(error => { console.error(error); process.exitCode = 1 })
