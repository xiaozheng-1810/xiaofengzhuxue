import { miniClient, miniHeaders, miniOrigin, miniRequest } from './miniTransport'

export type MiniProof = { path: string; name: string; size: number }
export type ProofFile = File | MiniProof

interface MiniFiles {
  getFileSystemManager(): {
    readFile(input: { filePath:string; success(result:{data:ArrayBuffer}):void; fail():void }): void
  }
  downloadFile(input: {url:string; header:Record<string,string>; success(result:{
    statusCode:number; tempFilePath:string; header?:Record<string,string>
  }):void; fail():void}):void
  previewImage(input:{urls:string[];success():void;fail():void}):void
  openDocument(input:{filePath:string;fileType:string;success():void;fail():void}):void
}

function platform() { return miniClient() as unknown as MiniFiles }

// wx.uploadFile 无法指定 JSON 分片类型。按服务端 @RequestPart 协议编码，文件原样传输。
function bytes(value:string) {
  const raw = encodeURIComponent(value).replace(/%([0-9a-f]{2})/gi, (_,hex:string)=>String.fromCharCode(parseInt(hex,16)))
  return Uint8Array.from(raw, c=>c.charCodeAt(0))
}
async function submit(path:string, input:object, headerName:string, token:string, proof?:ProofFile) {
  const boundary='----Xiaofeng'+Date.now().toString(36)+Math.random().toString(36).slice(2)
  const parts=[bytes(`--${boundary}\r\nContent-Disposition: form-data; name="form"\r\nContent-Type: application/json\r\n\r\n${JSON.stringify(input)}`)]
  if(proof){
    if(!('path' in proof) || proof.size>10*1024*1024) throw new Error('请重新选择不超过 10 MB 的经营证明')
    const ext=proof.name.toLowerCase().split('.').pop()
    if(!ext || !['png','jpg','jpeg','pdf'].includes(ext)) throw new Error('请选择 PDF、JPEG 或 PNG')
    const type=ext==='pdf'?'application/pdf':ext==='png'?'image/png':'image/jpeg'
    const data=await new Promise<ArrayBuffer>((resolve,reject)=>platform().getFileSystemManager().readFile({
      filePath:proof.path, success: r=>resolve(r.data), fail:()=>reject(new Error('无法读取证明文件'))
    }))
    parts.push(bytes(`\r\n--${boundary}\r\nContent-Disposition: form-data; name="proof"; filename="proof.${ext}"\r\nContent-Type: ${type}\r\n\r\n`),new Uint8Array(data))
  }
  parts.push(bytes(`\r\n--${boundary}--\r\n`))
  const body=new Uint8Array(parts.reduce((n,p)=>n+p.length,0))
  let offset=0
  for(const part of parts){body.set(part,offset);offset+=part.length}
  return miniRequest(path,'POST',{[headerName]:token,'Content-Type':'multipart/form-data; boundary='+boundary},body.buffer)
}
function open(path:string) {
  return new Promise<void>((resolve,reject)=>{
    const wx=platform()
    const fail=()=>reject(new Error('无法打开证明文件'))
    wx.downloadFile({url:miniOrigin()+'/api'+path,header:miniHeaders({}),fail,success:r=>{
      if(r.statusCode!==200) return fail()
      const mime=r.header?.['Content-Type']||r.header?.['content-type']||''
      if(mime.startsWith('image/')) wx.previewImage({urls:[r.tempFilePath],success:resolve,fail})
      else wx.openDocument({filePath:r.tempFilePath,fileType:mime.includes('wordprocessingml')?'docx':mime.includes('msword')?'doc':'pdf',success:resolve,fail})
    }})
  })
}
export const miniFiles={submit,open}
