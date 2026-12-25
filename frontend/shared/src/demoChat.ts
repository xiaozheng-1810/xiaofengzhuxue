import { demoArticles, findArticle, restrictedQuestion } from './demoPolicy'
import type { Action, ChatEvent } from './help'

const url = 'http://127.0.0.1:5176/policy'
type Reply = { answer: string; articles: number[]; model: string; kind: 'general'|'policy' }
type WxClient = {
  request(options: {
    url: string; method: 'POST'; data: object; header: Record<string,string>; timeout: number
    success(result: { statusCode: number; data: Reply }): void
    fail(): void
  }): { abort(): void }
}
declare const wx: WxClient | undefined

async function askModel(question: string, previous: string | undefined, signal: AbortSignal): Promise<Reply> {
  const data = { question, previous }
  const header = { 'Content-Type':'application/json' }
  if (typeof wx !== 'undefined' && wx.request) {
    return new Promise((resolve,reject) => {
      const task = wx.request({
        url, method:'POST', data, header, timeout:17000,
        success(result) { if (result.statusCode === 200) resolve(result.data); else reject() },
        fail() { reject() },
      })
      signal.addEventListener?.('abort', () => task.abort(), { once:true })
    })
  }
  const response = await fetch(url, {method:'POST',headers:header,body:JSON.stringify(data),signal,credentials:'omit'})
  if (!response.ok) throw new Error('Model unavailable')
  return response.json()
}

export async function demoChat(question: string, previous: string | undefined, signal: AbortSignal,
  receive: (frame: ChatEvent) => void) {
  if (signal.aborted) throw new Error('已停止回答')
  const text = (value: string) => receive({event:'delta',data:{text:value}})
  const action = (type: Action['type']) => receive({event:'action',data:{type,filters:{}}})
  const local = /^(有哪些在招岗位|在招岗位|岗位列表|找岗位|查看岗位|有哪些岗位|招聘岗位|推荐岗位|岗位)[？?]?$/.test(question) ? 'POSTS'
    : /^(本单位)?待审(核)?工时(有几条|有多少条)?[？?]?$/.test(question) ? 'UNIT_HOURS'
    : /^(查看|查询|查一下)?(我|本人)(的)?(本月)?(已确认)?工时(是多少|有多少)?[？?]?$|^我(本月|这个月)?有多少(已确认)?工时[？?]?$/.test(question) ? 'MY_HOURS' : undefined
  if (restrictedQuestion(question)) {
    text('小蜂仅提供制度咨询和本人授权查询。请勿输入个人敏感信息，业务操作请在对应页面办理。')
  } else if (local) {
    text('以下为当前演示数据。')
    action(local)
  } else {
    try {
      const result = await askModel(question, previous, signal)
      if (signal.aborted) throw new Error('已停止回答')
      if (result.model !== 'deepseek-flash' || !result.answer || !Array.isArray(result.articles) ||
        result.articles.some(n => !Number.isInteger(n) || !demoArticles[n-1])) throw new Error('Invalid reply')
      receive({event:'policy',data:{model:result.model,articles:result.articles}})
      text(result.answer)
    } catch {
      if (signal.aborted) throw new Error('已停止回答')
      const article = findArticle(question)
      text('大模型暂不可用。' + (article ? '以下为本地制度原文。\n'+article.title+'\n'+article.text : '请查阅下方制度原文或稍后重试。'))
    }
    if (/补卡|漏卡|(?:忘记|忘了|漏)(?:打卡|签到|签退)/.test(question)) action('MAKEUP')
  }
  receive({event:'done',data:{outcome:'DEMO'}})
}
