type MiniResponse = {
  statusCode: number
  data: unknown
  header: Record<string, string>
  cookies?: string[]
}
type MiniRequest = {
  request(options: {
    url: string
    method: 'GET' | 'POST' | 'PATCH' | 'PUT'
    header: Record<string, string>
    data?: object
    success(result: MiniResponse): void
    fail(): void
  }): void
}

let sessionCookie = ''

function miniClient(): MiniRequest | undefined {
  return (globalThis as typeof globalThis & { wx?: MiniRequest }).wx
}

export function isMiniProgram(): boolean {
  return typeof miniClient()?.request === 'function'
}

export function clearMiniSession(): void {
  sessionCookie = ''
}

export function miniRequest(path: string, method: 'GET' | 'POST' | 'PATCH' | 'PUT',
  headers: Record<string, string>, data?: object): Promise<MiniResponse> {
  const origin = import.meta.env.VITE_MP_API_ORIGIN as string | undefined
  if (!origin || !/^https:\/\/[^/?#]+$/i.test(origin)) {
    return Promise.reject(new Error('请配置小程序 HTTPS 服务地址'))
  }
  const client = miniClient()
  if (!client) return Promise.reject(new Error('小程序请求接口不可用'))
  return new Promise((resolve, reject) => {
    client.request({
      url: origin + '/api' + path,
      method,
      header: { ...headers, ...(sessionCookie ? { Cookie: sessionCookie } : {}) },
      data,
      success(result) {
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
  })
}
