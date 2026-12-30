// 在仓库根目录执行 node 原型图/V2/preview.mjs，仅向本机提供原型与静态素材。
import { createServer } from 'node:http'
import { readFile } from 'node:fs/promises'
const files = new Map([
  ['/', 'index.html'], ['/workspace.css', 'workspace.css'], ['/workspace.js', 'workspace.js'],
  ...['艺术设计/工作台-钟楼.png', '艺术设计/小蜂助学-美术概念样板-01.png',
    'frontend/shared/brand/bee-app-icon.png', 'frontend/shared/brand/bee-assistant.webp'].map(f=>['/'+f,'../../'+f])
])
const types = {html:'text/html; charset=utf-8',js:'text/javascript; charset=utf-8',css:'text/css; charset=utf-8',png:'image/png',webp:'image/webp'}
const server = createServer(async(req,res)=>{
  try {
    const name=files.get(decodeURIComponent(req.url.split('?')[0]))
    if(!name || req.method!=='GET' || req.headers.host!=='127.0.0.1:5174') {res.writeHead(404);res.end();return}
    const data=await readFile(new URL(name, import.meta.url))
    res.writeHead(200,{'Content-Type':types[name.split('.').pop()],'Cache-Control':'no-store','Referrer-Policy':'no-referrer',
      'Content-Security-Policy':"frame-ancestors 'none'; default-src 'self'; connect-src http://127.0.0.1:5176; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'"})
    res.end(data)
  } catch {res.writeHead(404);res.end()}
})
server.listen(5174,'127.0.0.1',async()=>{
  console.log('http://127.0.0.1:5174/')
  if(process.env.DEEPSEEK_API_KEY) await import('../../frontend/h5/scripts/demo-ai.mjs')
})
