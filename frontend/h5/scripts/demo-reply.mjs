import { demoArticles } from '../../shared/src/demoPolicy.ts'

export function validateReply(question, result) {
  // 普通聊天可能省略空引用列表。制度回复和显式传入的异常值仍按原规则校验。
  const sources = result?.kind === 'general' && result.articles === undefined ? [] : result?.articles
  if (typeof result?.answer !== 'string' || !Array.isArray(sources) ||
      !['general','policy'].includes(result.kind)) throw new Error('Invalid answer')
  const articles = [...new Set(sources)]
  if (articles.some(n => !Number.isInteger(n) || !demoArticles[n-1])) throw new Error('Invalid source')
  const policyTopic = /勤工助学|岗位|报名|候补|录用|排班|调班|请假|考勤|打卡|签到|签退|补卡|补报|工时|月结|工资|薪资|酬金|公示|申诉|资助|校规|学校.{0,6}(规定|制度|标准)/.test(question)
  if (!result.answer.trim() || (result.kind === 'policy' && !articles.length) ||
      (policyTopic && result.kind !== 'policy'))
    return { kind:'policy', answer:'未查到相关规定，请咨询资助管理中心。', articles:[] }
  if (result.kind === 'general' && articles.length) throw new Error('Invalid source for general answer')
  return { kind:result.kind, answer:result.answer.trim(), articles }
}
