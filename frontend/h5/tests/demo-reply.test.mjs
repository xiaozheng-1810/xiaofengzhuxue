import assert from 'node:assert/strict'
import test from 'node:test'
import { validateReply } from '../scripts/demo-reply.mjs'

const plan = { kind:'general', answer:'每天早上背单词，中午练听力，晚上复习。' }

test('普通聊天省略空引用列表仍返回完整回答', () => {
  assert.deepEqual(validateReply('给我一份英语学习计划', plan), { ...plan, articles:[] })
  for (const articles of [null, '3', [3]]) {
    assert.throws(() => validateReply('你好', { ...plan, articles }))
  }
})

test('制度问题不能借普通聊天绕过依据校验', () => {
  const question = '漏签退怎么补报？'
  assert.match(validateReply(question, plan).answer, /未查到相关规定/)
  const policy = { kind:'policy', answer:'按制度补报' }
  assert.throws(() => validateReply(question, policy))
  assert.throws(() => validateReply(question, { ...policy, articles:[999] }))
  assert.match(validateReply(question, { ...policy, articles:[] }).answer, /未查到相关规定/)
  assert.deepEqual(validateReply(question, { ...policy, articles:[3,3] }).articles, [3])
})
