const assert = require('node:assert/strict')
const ts = require('typescript')
const fs = require('node:fs')
const vm = require('node:vm')
const path = require('node:path')

function load(name, globals = {}) {
  const source = fs.readFileSync(path.join(__dirname, '../../shared/src', name + '.ts'), 'utf8')
  const { outputText } = ts.transpileModule(source, { compilerOptions: {
    target: ts.ScriptTarget.ES2022, module: ts.ModuleKind.CommonJS,
  } })
  const context = { exports: {}, ...globals }
  vm.runInNewContext(outputText, context)
  return context.exports
}

const policy = load('demoPolicy')
const calls = []
const wx = { request(options) {
  calls.push(options)
  if (calls.length === 1) options.success({statusCode:200, data:{model:'deepseek-flash',kind:'policy',answer:'公开制度回答',articles:[3]}})
  else if (calls.length === 2) options.success({statusCode:200, data:{model:'deepseek-flash',kind:'general',answer:'你好呀，我是小蜂！',articles:[]}})
  else options.fail()
  return { abort() {} }
} }
const { demoChat } = load('demoChat', {wx, require: name => {
  assert.equal(name,'./demoPolicy')
  return policy
}})
async function ask(question,previous) {
  const events = []
  await demoChat(question,previous,new AbortController().signal,event => events.push(event))
  return events
}
async function run() {
  for (const question of ['帮我提交报名','查别人的工时','学号12345678']) {
    assert.match((await ask(question))[0].data.text,/仅提供/)
  }
  assert.equal((await ask('我的工时'))[1].data.type,'MY_HOURS')
  assert.equal((await ask('有哪些在招岗位？'))[1].data.type,'POSTS')
  assert.equal(calls.length,0)
  const result = await ask('驳回后呢？','补卡怎么办？')
  assert.equal(result[0].data.articles[0],3)
  assert.equal(result[1].data.text,'公开制度回答')
  assert.equal(calls[0].url,'http://127.0.0.1:5176/policy')
  assert.deepEqual(Object.keys(calls[0].data).sort(),['previous','question'])
  assert.equal(calls[0].data.previous,'补卡怎么办？')
  const general = await ask('你好呀')
  assert.equal(general[1].data.text,'你好呀，我是小蜂！')
  assert.equal(general[0].data.articles.length,0)
  assert.equal(policy.restrictedQuestion('别人说学习很难，我该怎么办？'),false)
  assert.equal(policy.restrictedQuestion('查别人的工时'),true)
  const fallback = await ask('结算公示期限')
  assert.match(fallback[0].data.text,/本地制度原文/)
  assert.equal(fallback.some(event => event.event === 'policy'),false)
  console.log('微信问答模拟传输、引用、只读查询、拒答和降级通过')
}
run().catch(error => { console.error(error); process.exitCode = 1 })
