import { ApiError, clearCsrf, csrf, downloadResource, readResponse, request, type Page, type SessionUser } from './index'
import { clearMiniSession, isMiniProgram, miniRequest } from './miniTransport'
import { queryPath } from './recruitment'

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
function miniError(status: number, data: unknown) {
  const detail = data as { code?: string; message?: string; traceId?: string }
  const code = detail?.code || (status === 401 ? 'UNAUTHENTICATED' : 'SERVICE_UNAVAILABLE')
  if (code === 'UNAUTHENTICATED' || code === 'CSRF_INVALID') clearCsrf()
  if (code === 'UNAUTHENTICATED') clearMiniSession()
  return new ApiError(status, code, detail?.message || '服务暂时无法响应，请重试', detail?.traceId)
}

export async function miniOriginal(item: Policy | Chunk) {
  const path = '/help/documents/' + encodeURIComponent(item.documentId) + '/original'
  if (item.documentType !== 'MARKDOWN') return downloadResource(path, item.title)
  const response = await miniRequest(path, 'GET', { Accept: 'text/markdown, text/plain, */*' })
  if (response.statusCode !== 200 || typeof response.data !== 'string') throw miniError(response.statusCode, response.data)
  return response.data
}
export function feedback(id: string, rating: Rating, comment: string) {
  return request('/ai/answers/' + encodeURIComponent(id) + '/feedback',
    { method: 'POST', json: { rating, comment: comment.trim() || undefined } })
}

export interface SavedMessage {
  question: string
  text: string
  id?: string
  action?: Action
  done?: boolean
  error?: string
  retry?: boolean
  rating?: Rating
  sources: Chunk[]
  policy?: { model: string; articles: number[] }
  rejected?: boolean
}

export interface Conversation {
  key: number
  conversationId?: string
  updated: number
  messages: SavedMessage[]
}
interface History {
  owner: string
  active?: number
  items: Conversation[]
}

const historyKey = 'xiaofeng.help.v1'
let inMemory: History | undefined

export function historyOwner(actor: SessionUser) {
  return JSON.stringify([actor.accountId, actor.expiresAt, actor.unitId, actor.qualificationStatus,
    [...actor.roles].sort(), [...actor.permissions].sort()])
}

// Store only the conversation and query instructions. Results from business APIs and
// feedback drafts are deliberately excluded, even when the browser falls back to memory.
function mask(text: string) {
  return text.replace(/[\w.+-]+@[\w.-]+|(?:姓名|学号|电话|账号|密码|身份证|联系方式)\s*[:：是为]?\s*[^，。\s、？?]+|\d{6,}|sk-[a-z0-9_-]+/gi, '***')
}
export function savedMessage(turn: SavedMessage): SavedMessage {
  const { id, done, action, sources, policy, rating, retry, rejected } = turn
  return {
    question: rejected ? '已拦截越界请求' : mask(turn.question),
    text: mask(turn.text), id, done, sources, policy, rating, rejected,
    action: done ? action : undefined,
    error: turn.error ? mask(turn.error) : undefined, retry,
  }
}

export function readHistory(owner: string): History {
  const empty = { owner, items: [] }
  try {
    const value = typeof sessionStorage === 'undefined' ? inMemory
      : JSON.parse(sessionStorage.getItem(historyKey) || 'null') as History | null
    if (value?.owner === owner && Array.isArray(value.items) &&
      value.items.every(item => Array.isArray(item.messages) && item.messages.length &&
        item.messages.every(message => typeof message.question === 'string' && Array.isArray(message.sources)))) {
      return value
    }
  } catch { /* Storage disabled or malformed. */ }
  writeHistory(empty)
  return empty
}

export function writeHistory(history: History) {
  try {
    if (typeof sessionStorage === 'undefined') {
      inMemory = history
      return
    }
    sessionStorage.setItem(historyKey, JSON.stringify(history))
  } catch {
    try { sessionStorage.removeItem(historyKey) } catch { /* Storage disabled. */ }
  }
}

function eventParser(receive: (frame: ChatEvent) => void, interrupted: ApiError) {
  let buffer = ''
  let ended = false
  return (text: string, final = false) => {
    if (ended) return true
    buffer += text
    const frames = buffer.split(/\r?\n\r?\n/)
    buffer = frames.pop() ?? ''
    for (const frame of frames) {
      const event = /^event: *(\w+)/m.exec(frame)?.[1]
      const data = /^data: *(.*)$/m.exec(frame)?.[1]
      if (!event || !data) continue
      let parsed
      try { parsed = JSON.parse(data) } catch { throw interrupted }
      receive({ event, data: parsed } as ChatEvent)
      if (event === 'done' || event === 'error') {
        ended = true
        return true
      }
    }
    if (final) throw interrupted
    return false
  }
}

// Some WeChat runtimes lack TextDecoder. Decode complete lines, retaining the
// last partial UTF-8 sequence until the next chunk or the end of the response.
function miniDecoder() {
  let bytes = ''
  return (chunk?: ArrayBuffer) => {
    let text = ''
    if (chunk) {
      for (const byte of new Uint8Array(chunk)) {
        bytes += '%' + byte.toString(16).padStart(2, '0')
        if (byte === 10) { text += decodeURIComponent(bytes); bytes = '' }
      }
    } else {
      text = decodeURIComponent(bytes)
      bytes = ''
    }
    return text
  }
}

function isEventStream(headers?: Record<string, string>) {
  return !!headers && Object.keys(headers).some(name =>
    name.toLowerCase() === 'content-type' && /^text\/event-stream\b/i.test(headers[name]))
}

export async function chat(question: string, conversationId: string | undefined, signal: AbortSignal,
  receive: (frame: ChatEvent) => void) {
  const token = await csrf()
  const headers = { Accept: 'text/event-stream, application/json', 'Content-Type': 'application/json', [token.headerName]: token.token }
  const body = { question, conversationId }
  const interrupted = new ApiError(0, 'AI_STREAM_INTERRUPTED', '回答中断，已保留收到的内容，请重试')
  const parse = eventParser(receive, interrupted)
  if (isMiniProgram()) {
    const decode = miniDecoder()
    let pending = ''
    let received = false
    const response = await miniRequest('/ai/chat', 'POST', headers, body, {
      signal,
      chunk(bytes, meta) {
        received = true
        pending += decode(bytes)
        if (isEventStream(meta)) { parse(pending); pending = '' }
      },
    }).catch(error => {
      if (error instanceof ApiError) throw error
      throw received ? interrupted : new ApiError(0, 'NETWORK_ERROR', error.message)
    })
    if (signal.aborted) return
    const data = received ? pending + decode() : response.data
    if (response.statusCode !== 200 || !isEventStream(response.header)) {
      let error = data
      if (typeof data === 'string') {
        try { error = JSON.parse(data) } catch { throw interrupted }
      }
      throw miniError(response.statusCode, error)
    }
    if (typeof data !== 'string') throw interrupted
    parse(data, true)
    return
  }
  const response = await fetch('/api/ai/chat', {
    method: 'POST', credentials: 'same-origin', signal, headers, body: JSON.stringify(body),
  })
  if (!response.ok || !response.headers.get('content-type')?.startsWith('text/event-stream')) {
    await readResponse(response)
    throw interrupted
  }
  if (!response.body) throw interrupted
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  try {
    while (true) {
      const { done, value } = await reader.read()
      if (done) throw interrupted
      if (parse(decoder.decode(value, { stream: true }))) return
    }
  } finally {
    await reader.cancel().catch(() => undefined)
  }
}
