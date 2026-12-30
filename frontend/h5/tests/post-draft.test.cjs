const { test } = require('node:test')
const assert = require('node:assert/strict')
const fs = require('node:fs')
const ts = require('typescript')
const source = fs.readFileSync(__dirname + '/../../shared/src/recruitment.ts', 'utf8')
const api = {}
const code = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 } })
new Function('exports', 'require', code.outputText)(api, () => ({}))

const valid = { title: ' 图书整理 ', description: ' 整理书架 ', categoryId: '1', locationId: '2',
  hourlyRate: '20', amount: '', condition: 'FULL_SHIFT' }

test('岗位时薪和补贴按两位小数字符串提交，不舍入超出精度的输入', () => {
  const { draft } = api.preparePostDraft({ ...valid, amount: '2.5' })
  assert.equal(draft.hourlyRate, '20.00')
  assert.equal(draft.subsidy.amount, '2.50')
  assert.equal(draft.title, '图书整理')
  for (const hourlyRate of ['0', '0.00', '-1', '2.999', '1e2', '10000000000']) {
    assert.equal(api.preparePostDraft({ ...valid, hourlyRate }).draft, undefined)
  }
})

test('空表单同时标记所有必填项', () => {
  const { issues, draft } = api.preparePostDraft({ ...valid, title: ' ', description: '', hourlyRate: '', categoryId: '', locationId: '' })
  assert.equal(draft, undefined)
  assert.deepEqual(Object.keys(issues).sort(), ['categoryId','description','hourlyRate','locationId','title'])
})

test('补贴阈值仅在有补贴且按分钟核定时必填', () => {
  const fields = { ...valid, amount: '1', condition: 'MIN_APPROVED_MINUTES' }
  assert.ok(api.preparePostDraft(fields).issues.thresholdMinutes)
  assert.equal(api.preparePostDraft({ ...fields, thresholdMinutes: '60' }).draft.subsidy.thresholdMinutes, 60)
  assert.equal(api.preparePostDraft({ ...fields, amount: '' }).draft.subsidy, null)
  assert.equal(api.preparePostDraft({ ...valid, amount: '1', thresholdMinutes: '60' }).draft.subsidy.thresholdMinutes, undefined)
})
