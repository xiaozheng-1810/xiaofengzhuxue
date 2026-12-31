const assert = require('node:assert/strict')
const fs = require('node:fs')
const path = require('node:path')
const vm = require('node:vm')
const ts = require('typescript')

function load(origin, client, extraContext) {
  const source = fs.readFileSync(path.join(__dirname, '../../shared/src/miniTransport.ts'), 'utf8')
    .replace('import.meta.env.VITE_MP_API_ORIGIN', JSON.stringify(origin))
  const code = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText
  const context = { exports: {}, wx: client, Promise, Error, ...extraContext }
  vm.runInNewContext(code, context)
  return context.exports
}

async function run() {
  const calls = []
  let cookie = 'JSESSIONID=anonymous; Path=/api; HttpOnly'
  const transport = load('https://example.test', {
    request(options) {
      calls.push(options)
      options.success({ statusCode: 200, data: { code: 'OK' }, header: { 'Set-Cookie': cookie } })
    },
  })
  await transport.miniRequest('/auth/csrf', 'GET', {})
  cookie = 'JSESSIONID=authenticated; Path=/api; HttpOnly'
  await transport.miniRequest('/auth/login', 'POST', { 'X-CSRF-TOKEN': 'token' }, { username: 'student' })
  assert.equal(calls[1].header.Cookie, 'JSESSIONID=anonymous')
  assert.equal(calls[1].header['X-CSRF-TOKEN'], 'token')
  await transport.miniRequest('/auth/me', 'GET', {})
  assert.equal(calls[2].header.Cookie, 'JSESSIONID=authenticated')
  transport.clearMiniSession()
  await transport.miniRequest('/auth/csrf', 'GET', {})
  assert.equal(calls[3].header.Cookie, undefined)
  assert.equal(calls[3].url, 'https://example.test/api/auth/csrf')
  const invalid = load('http://example.test', { request() { throw new Error('should not send') } })
  await assert.rejects(invalid.miniRequest('/auth/me', 'GET', {}), /HTTPS/)
  const offline = load('https://example.test', { request(options) { options.fail() } })
  await assert.rejects(offline.miniRequest('/auth/me', 'GET', {}), /无法连接/)
  const client = { request() { throw new Error('浏览器不应走小程序通道') } }
  const mini = load('https://example.test', client)
  assert.equal(mini.isMiniProgram(), true)
  const h5 = load('https://example.test', client, { document: {} })
  assert.equal(h5.isMiniProgram(), false)
  process.stdout.write('小程序传输测试通过\n')
}
run().catch(error => { console.error(error); process.exitCode = 1 })
