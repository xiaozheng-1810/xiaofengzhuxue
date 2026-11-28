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

function csrf(): Promise<CsrfToken> {
  if (!csrfRequest) {
    csrfRequest = request<CsrfToken>('/auth/csrf').then(({ data }) => data).catch((error: unknown) => {
      csrfRequest = undefined
      throw error
    })
  }
  return csrfRequest
}

interface RequestOptions {
  method?: 'GET' | 'POST' | 'PATCH'
  json?: object
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<ApiResponse<T>> {
  const method = options.method ?? 'GET'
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
      body: options.json === undefined ? undefined : JSON.stringify(options.json),
    })
  } catch {
    throw new ApiError(0, 'NETWORK_ERROR', '无法连接服务，请检查网络后重试')
  }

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
    const details = body?.data as { fields?: FieldIssue[] } | undefined
    throw new ApiError(response.status, body?.code ?? 'SERVICE_UNAVAILABLE',
      body?.message ?? '服务暂时无法响应，请重试',
      body?.traceId ?? response.headers.get('X-Trace-Id') ?? '',
      details?.fields ?? [])
  }
  return body
}

export async function signIn(username: string, password: string): Promise<SessionUser> {
  const result = await request<SessionUser>('/auth/login', { method: 'POST', json: { username, password } })
  csrfRequest = undefined
  return result.data
}

export async function signOut(): Promise<void> {
  await request<null>('/auth/logout', { method: 'POST' })
  csrfRequest = undefined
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
