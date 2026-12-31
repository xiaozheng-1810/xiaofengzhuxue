type MiniResponse = {
  statusCode: number
  data: unknown
  header: Record<string, string>
  cookies?: string[]
}
type MiniRequest = {
  canIUse?(feature: string): boolean
  request(options: {
    url: string
    method: 'GET' | 'POST' | 'PATCH' | 'PUT'
    header: Record<string, string>
    data?: object
    enableChunked?: boolean
    success(result: MiniResponse): void
    fail(): void
  }): {
    abort(): void
    onChunkReceived?(listener: (event: { data: ArrayBuffer }) => void): void
    onHeadersReceived?(listener: (event: { header: Record<string, string> }) => void): void
  }
}

let sessionCookie = ''

export function miniClient(): MiniRequest | undefined {
  return (globalThis as typeof globalThis & { wx?: MiniRequest }).wx
}

export function isMiniProgram(): boolean {
  // uni-app 的 H5 运行时同样会挂载 wx.request，浏览器里应继续走同源 /api。
  return typeof document === 'undefined' && typeof miniClient()?.request === 'function'
}

export function clearMiniSession(): void {
  sessionCookie = ''
}

export function miniOrigin(): string {
  const origin = import.meta.env.VITE_MP_API_ORIGIN as string | undefined
  if (!origin || (!/^https:\/\/[^/?#@\s]+$/i.test(origin) && origin !== 'http://127.0.0.1:18083')) {
    throw new Error('请配置小程序 HTTPS 服务地址')
  }
  return origin
}

export function miniHeaders(headers: Record<string, string>): Record<string, string> {
  return { ...headers, ...(sessionCookie ? { Cookie: sessionCookie } : {}) }
}

export async function miniRequest(path: string, method: 'GET' | 'POST' | 'PATCH' | 'PUT',
  headers: Record<string, string>, data?: object,
  stream?: { signal: AbortSignal; chunk: (data: ArrayBuffer, headers?: Record<string, string>) => void }): Promise<MiniResponse> {
  const origin = miniOrigin()
  const client = miniClient()
  if (!client) throw new Error('小程序请求接口不可用')
  if (stream?.signal.aborted) throw new Error('已停止回答')
  const chunked = stream && client.canIUse?.('request.object.enableChunked')
  return new Promise((resolve, reject) => {
    const task = client.request({
      url: origin + '/api' + path,
      method,
      header: miniHeaders(headers),
      ...(chunked ? { enableChunked: true } : {}),
      data,
      success(result) {
        if (stream?.signal.aborted) return reject(new Error('已停止回答'))
        const setCookie = result.header['Set-Cookie'] || result.header['set-cookie']
        const cookies = [...(result.cookies || []), ...(setCookie ? [setCookie] : [])]
        for (const cookie of cookies) {
          const match = /(?:^|,\s*)(JSESSIONID=[^;,\s]*)/i.exec(cookie)
          if (match) sessionCookie = match[1] === 'JSESSIONID=' ? '' : match[1]!
        }
        resolve(result)
      },
      fail() { reject(new Error('无法连接服务，请检查网络后重试')) },
    })
    if (!stream) return
    stream.signal.addEventListener('abort', () => task.abort(), { once: true })
    if (!chunked) return
    let responseHeaders: Record<string, string> | undefined
    task.onHeadersReceived?.(event => { responseHeaders = event.header })
    task.onChunkReceived?.(event => {
      if (stream.signal.aborted) return
      try { stream.chunk(event.data, responseHeaders) }
      catch (error) { reject(error); task.abort() }
    })
  })
}
