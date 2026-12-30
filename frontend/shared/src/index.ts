import { miniFiles, type ProofFile } from './miniFiles'
import { clearMiniSession, isMiniProgram, miniRequest } from './miniTransport'

export interface ApiResponse<T> {
  code: string
  message: string
  data: T
  traceId: string
}

export interface Page<T> {
  items: T[]
  page: number
  pageSize: number
  total: number
}

export interface DictionaryItem {
  itemId: string
  code: string
  name: string
  active: boolean
}

export interface SessionUser {
  accountId: string
  displayName: string
  roles: string[]
  permissions: string[]
  menus: { code: string; label: string; path: string }[]
  qualificationStatus?: string
  unitId?: string
  expiresAt: string
}

interface CsrfToken {
  headerName: string
  token: string
}

interface FieldIssue {
  field: string
  message: string
}

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
    readonly traceId = '',
    readonly fields: FieldIssue[] = [],
  ) {
    super(message)
    this.name = 'ApiError'
  }
}

let csrfRequest: Promise<CsrfToken> | undefined

export function clearCsrf() { csrfRequest = undefined }

export function csrf(): Promise<CsrfToken> {
  if (!csrfRequest) {
    csrfRequest = request<CsrfToken>('/auth/csrf').then(({ data }) => data).catch((error: unknown) => {
      csrfRequest = undefined
      throw error
    })
  }
  return csrfRequest
}

interface RequestOptions {
  method?: 'GET' | 'POST' | 'PATCH' | 'PUT'
  json?: object
  form?: FormData
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<ApiResponse<T>> {
  const method = options.method ?? 'GET'
  if (isMiniProgram()) {
    if (options.form) throw new ApiError(0, 'UNSUPPORTED', '请在网页端办理文件上传')
    const headers: Record<string, string> = { Accept: 'application/json' }
    if (method !== 'GET') {
      const token = await csrf()
      headers[token.headerName] = token.token
    }
    if (options.json !== undefined) headers['Content-Type'] = 'application/json'
    let response
    try {
      response = await miniRequest(path, method, headers, options.json)
    } catch (error) {
      throw new ApiError(0, 'NETWORK_ERROR', error instanceof Error ? error.message : '无法连接服务，请检查网络后重试')
    }
    const body = response.data as ApiResponse<T> | undefined
    if (response.statusCode < 200 || response.statusCode >= 300 || body?.code !== 'OK') {
      if (body?.code === 'UNAUTHENTICATED' || body?.code === 'CSRF_INVALID') csrfRequest = undefined
      if (body?.code === 'UNAUTHENTICATED') { clearMiniSession(); clearHelpHistory() }
      const details = body?.data as { fields?: FieldIssue[] } | undefined
      throw new ApiError(response.statusCode, body?.code ?? 'SERVICE_UNAVAILABLE',
        body?.message ?? '服务暂时无法响应，请重试', body?.traceId ?? '', details?.fields ?? [])
    }
    return body
  }
  const headers = new Headers({ Accept: 'application/json' })
  if (method !== 'GET') {
    const token = await csrf()
    headers.set(token.headerName, token.token)
  }
  if (options.json !== undefined) {
    headers.set('Content-Type', 'application/json')
  }

  let response: Response
  try {
    response = await fetch('/api' + path, {
      method,
      headers,
      credentials: 'same-origin',
      body: options.form ?? (options.json === undefined ? undefined : JSON.stringify(options.json)),
    })
  } catch {
    throw new ApiError(0, 'NETWORK_ERROR', '无法连接服务，请检查网络后重试')
  }

  return readResponse<T>(response)
}

export async function readResponse<T>(response: Response): Promise<ApiResponse<T>> {
  let body: ApiResponse<T> | undefined
  try {
    body = await response.json() as ApiResponse<T>
  } catch {
    // A reverse proxy can return an HTML error page.
  }

  if (!response.ok || body?.code !== 'OK') {
    if (body?.code === 'UNAUTHENTICATED' || body?.code === 'CSRF_INVALID') {
      csrfRequest = undefined
    }
    if (body?.code === 'UNAUTHENTICATED') clearHelpHistory()
    const details = body?.data as { fields?: FieldIssue[] } | undefined
    throw new ApiError(response.status, body?.code ?? 'SERVICE_UNAVAILABLE',
      body?.message ?? '服务暂时无法响应，请重试',
      body?.traceId ?? response.headers.get('X-Trace-Id') ?? '',
      details?.fields ?? [])
  }
  return body
}

function clearHelpHistory() {
  try { if (typeof sessionStorage !== 'undefined') sessionStorage.removeItem('xiaofeng.help.v1') } catch { /* storage unavailable */ }
}

export async function signIn(username: string, password: string): Promise<SessionUser> {
  const result = await request<SessionUser>('/auth/login', { method: 'POST', json: { username, password } })
  csrfRequest = undefined
  clearHelpHistory()
  return result.data
}

export async function signOut(): Promise<void> {
  await request<null>('/auth/logout', { method: 'POST' })
  csrfRequest = undefined
  clearMiniSession()
  clearHelpHistory()
}

export function currentUser() {
  return request<SessionUser>('/auth/me')
}

export function activeColleges() {
  return request<DictionaryItem[]>('/dictionaries/colleges')
}

export function errorMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '操作未完成，请稍后重试'
}

export type QualificationStatus = 'PENDING' | 'APPROVED' | 'RETURNED'
export type QualificationType = 'STUDENT' | 'EMPLOYER'

export interface StudentForm {
  fullName: string
  studentNo: string
  collegeId: string
}

export interface EmployerForm {
  unitName: string
  unitTypeCode: string
  contactName: string
  contactPhone: string
}

interface RegistrationAccount {
  username: string
  password: string
}

export interface Qualification {
  applicationId: string
  type: QualificationType
  status: QualificationStatus
  submittedAt: string
  reviewReason?: string
  reviewerId?: string
  hardshipRecognized?: boolean
  student?: StudentForm & { collegeName: string }
  employer?: EmployerForm & { hasProof: boolean }
  history: { status: QualificationStatus; at: string; reason?: string }[]
}

export const qualificationLabels: Record<QualificationStatus, string> = {
  PENDING: '待审核', APPROVED: '已通过', RETURNED: '已退回',
}

export function activeUnitTypes() {
  return request<DictionaryItem[]>('/dictionaries/unit-types')
}

export function registerStudent(input: StudentForm & RegistrationAccount) {
  return request<Qualification>('/auth/registrations/student', { method: 'POST', json: input })
}

export function registerEmployer(input: EmployerForm & RegistrationAccount, proof?: ProofFile) {
  if (isMiniProgram()) return submitMiniQualification('/auth/registrations/employer', input, proof)
  return request<Qualification>('/auth/registrations/employer', {
    method: 'POST', form: multipartQualification(input, proof),
  })
}

export function myQualification() {
  return request<Qualification>('/me/qualification')
}

export function resubmitQualification(input: StudentForm | EmployerForm, proof?: ProofFile) {
  if (isMiniProgram()) return submitMiniQualification('/me/qualification/resubmit', input, proof)
  return request<Qualification>('/me/qualification/resubmit', {
    method: 'POST', form: multipartQualification(input, proof),
  })
}

async function submitMiniQualification(path: string, input: object, proof?: ProofFile) {
  const token = await csrf()
  const raw = await miniFiles.submit(path, input, token.headerName, token.token, proof)
    .catch((e: Error) => { throw new ApiError(0, 'NETWORK_ERROR', e.message) })
  const body = raw.data as ApiResponse<Qualification>
  if (body?.code !== 'OK' || raw.statusCode >= 400) {
    if (body?.code === 'CSRF_INVALID' || body?.code === 'UNAUTHENTICATED') csrfRequest = undefined
    throw new ApiError(raw.statusCode, body?.code || 'UPLOAD_FAILED', body?.message || '提交资料失败', body?.traceId)
  }
  return body
}

function multipartQualification(input: StudentForm | EmployerForm, proof?: ProofFile) {
  const form = new FormData()
  form.append('form', new Blob([JSON.stringify(input)], { type: 'application/json' }))
  if (proof && !('path' in proof)) form.append('proof', proof)
  return form
}

export function listQualifications(filters: {
  page: number; pageSize: number; type?: QualificationType; status?: QualificationStatus
}) {
  const params = new URLSearchParams({ page: String(filters.page), pageSize: String(filters.pageSize) })
  if (filters.type) params.set('type', filters.type)
  if (filters.status) params.set('status', filters.status)
  return request<Page<Qualification>>('/qualification-applications?' + params)
}

function qualificationPath(applicationId: string) {
  return '/qualification-applications/' + encodeURIComponent(applicationId)
}

export function qualificationDetail(applicationId: string) {
  return request<Qualification>(qualificationPath(applicationId))
}

export function reviewQualification(applicationId: string, decision: 'APPROVE' | 'RETURN', reason?: string) {
  return request<Qualification>(qualificationPath(applicationId) + '/review', {
    method: 'POST', json: reason ? { decision, reason } : { decision },
  })
}

export function updateHardship(applicationId: string, recognized: boolean) {
  return request<Qualification>(qualificationPath(applicationId) + '/hardship', {
    method: 'PATCH', json: { recognized },
  })
}

export async function downloadResource(path: string, defaultName: string) {
  if (isMiniProgram()) return miniFiles.open(path).catch(() => { throw new ApiError(0,'DOWNLOAD_FAILED','无法打开文件，请重试') })
  let response: Response
  try {
    response = await fetch('/api' + path, { credentials: 'same-origin' })
  } catch {
    throw new ApiError(0, 'NETWORK_ERROR', '无法连接服务，请检查网络后重试')
  }
  if (!response.ok || response.headers.get('Content-Type')?.includes('application/json')) {
    const body = await response.json().catch(() => undefined) as ApiResponse<null> | undefined
    if (body?.code === 'UNAUTHENTICATED') csrfRequest = undefined
    throw new ApiError(response.status, body?.code ?? 'SERVICE_UNAVAILABLE',
      body?.message ?? '文件无法下载，请重试', body?.traceId)
  }
  const disposition = response.headers.get('Content-Disposition') ?? ''
  const encodedName = /filename\*=UTF-8''([^;]+)/i.exec(disposition)?.[1]
  const file = await response.blob()
  const href = URL.createObjectURL(file)
  const anchor = document.createElement('a')
  anchor.href = href
  anchor.download = encodedName ? decodeURIComponent(encodedName) : defaultName
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  setTimeout(() => URL.revokeObjectURL(href), 1000)
}

export function downloadQualificationProof(applicationId: string) {
  return downloadResource(qualificationPath(applicationId) + '/proof', '经营证明')
}

export interface Message {
  messageId: string
  type: string
  title: string
  summary: string
  target?: { type: string; id: string; shiftId?: string; applicationId?: string }
  createdAt: string
  readAt?: string
}

export function listMessages(filters: { page: number; unread?: boolean }) {
  const query = 'page=' + encodeURIComponent(String(filters.page)) + '&pageSize=20' +
    (filters.unread === undefined ? '' : '&unread=' + encodeURIComponent(String(filters.unread)))
  return request<Page<Message>>('/messages?' + query)
}

export function markMessageRead(id: string) {
  return request<Message>('/messages/' + encodeURIComponent(id) + '/read', { method: 'PATCH' })
}
