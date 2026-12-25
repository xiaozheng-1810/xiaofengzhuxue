import { ApiError, csrf, isDemoMode, readResponse, request, type Page } from './index'
import { queryPath } from './recruitment'
import { demoChat } from './demoChat'

export interface PolicyInput {
  policyCode: string
  title: string
  version: string
  documentType: 'PDF' | 'WORD' | 'MARKDOWN'
  effectiveDate: string
  originalUrl?: string
}
export interface Policy extends PolicyInput {
  documentId: string
  status: 'DRAFT' | 'ACTIVE' | 'RETIRED'
  originalPath: string
}
export interface Chunk extends Omit<Policy, 'status' | 'policyCode'> {
  chunkId: string
  articleNo: string
  excerpt: string
}

export type Rating = 'HELPFUL' | 'UNHELPFUL'
export type Action = {
  type: 'POSTS' | 'MY_HOURS' | 'UNIT_HOURS' | 'MAKEUP'
  filters: { month?: string; keyword?: string; postNo?: string; categoryId?: string; locationId?: string; from?: string; to?: string }
}
export type ChatEvent =
  | { event: 'policy'; data: { model: string; articles: number[] } }
  | { event: 'meta'; data: { answerId: string; conversationId: string } }
  | { event: 'delta'; data: { text: string } }
  | { event: 'sources'; data: { items: Chunk[] } }
  | { event: 'action'; data: Action }
  | { event: 'fallback'; data: { message: string; consultationText: string } }
  | { event: 'done'; data: { outcome: string } }
  | { event: 'error'; data: { message: string; retryable: boolean } }

export function policies(page: number, keyword: string) {
  return request<Page<Policy>>(queryPath('/help/documents', { keyword, page, pageSize: 5 }))
}
export function feedback(id: string, rating: Rating, comment: string) {
  return request('/ai/answers/' + encodeURIComponent(id) + '/feedback',
    { method: 'POST', json: { rating, comment: comment.trim() || undefined } })
}

export async function chat(question: string, conversationId: string | undefined, signal: AbortSignal,
  receive: (frame: ChatEvent) => void, previous?: string) {
  if (isDemoMode()) return demoChat(question,previous,signal,receive)
  const token = await csrf()
  const response = await fetch('/api/ai/chat', {
    method: 'POST', credentials: 'same-origin', signal,
    headers: { Accept: 'text/event-stream, application/json', 'Content-Type': 'application/json', [token.headerName]: token.token },
    body: JSON.stringify({ question, conversationId }),
  })
  const interrupted = new ApiError(0, 'AI_STREAM_INTERRUPTED', '回答中断，已保留收到的内容，请重试')
  if (!response.ok || !response.headers.get('content-type')?.startsWith('text/event-stream')) {
    await readResponse(response)
    throw interrupted
  }
  if (!response.body) throw interrupted
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  try {
    while (true) {
      const { done, value } = await reader.read()
      if (done) throw interrupted
      buffer += decoder.decode(value, { stream: true })
      const frames = buffer.split(/\r?\n\r?\n/)
      buffer = frames.pop() ?? ''
      for (const frame of frames) {
        const event = /^event:\s*(\w+)/m.exec(frame)?.[1]
        const data = /^data: *(.*)$/m.exec(frame)?.[1]
        if (!event || !data) continue
        receive({ event, data: JSON.parse(data) } as ChatEvent)
        if (event === 'done' || event === 'error') return
      }
    }
  } finally {
    await reader.cancel().catch(() => undefined)
  }
}
