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
  assert.equal((await demoRequest('/work-hours/demo-work/audit', 'POST')).status, 'PENDING_CENTER')
  await assert.rejects(demoRequest('/unsupported', 'POST'), error => error.code === 'DEMO_UNAVAILABLE')
  process.stdout.write('本地演示流程测试通过\n')
}
run().catch(error => { console.error(error); process.exitCode = 1 })
