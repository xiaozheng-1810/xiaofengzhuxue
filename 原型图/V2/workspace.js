// 开发文档/勤工助学演示制度.md v1.0，保留条款正文，省略仓库内的需求链接。
const demoArticles = [
  { title: '第一条 资格与岗位', text: '学生完成注册并通过在校资格审核后，可按岗位要求报名。用工单位通过入驻审核后，可以提交岗位及班次。岗位经中心审批后发布，学生可查看岗位、时薪、地点、班次及报名截止时间。' },
  { title: '第二条 报名、候补及排班', text: '学生按班次报名。班次开放候补时，可登记候补。是否录用及最终排班以系统通知和「我的班次」为准。录用后如需请假或调班，在对应班次发起申请并查看处理结果。' },
  { title: '第三条 扫码考勤及漏卡补报', text: '学生到达指定工作地点后，可在 H5 的「考勤」页面选择签到或签退并扫描地点码。漏打卡时，在对应记录填写实际时间和原因。首次补报和驳回后重提均须在排定班次结束后未满 48 小时时提交，以服务端收到请求的时间为准。用工方核实后，结果用于工时计算。' },
  { title: '第四条 工时确认及月度上限', text: '学生核对工时后提交确认，再由用工方审核和中心复核锁定。若记录有异议，可按页面流程处理。月度工时上限以当月生效的配置为准，跨月工时按北京时间月初拆分。实际工时超额时保留实绩，超出上限的计薪分钟须有相关用工方批准依据。' },
  { title: '第五条 结算公示及申诉', text: '学生可从「我的」进入「个人结算」，查看并核对本人结算明细。公示期限从本人结算单实际发布时起算，默认连续 72 小时，具体截止时间以页面显示为准。公示期内可对有争议的岗位明细提起申诉。用工方先核实本单位相关记录，资助管理中心作出最终决定。' },
  { title: '第六条 制度咨询与办理入口', text: '学生和用工方可在「小蜂」查阅制度原文。小蜂提供制度解释、授权查询和页面指引。报名、补报和审核等事项由用户在对应页面办理。需要进一步解释时，请联系资助管理中心。' },
]

function restrictedQuestion(question) {
  const text = question.replace(/\s/g,'')
  return /(?:他人|别人|同学的|其他学生|其他单位|别的单位|外单位).{0,15}(工时|信息|工资|薪酬|结算|报名|账号|联系方式)|学号|身份证|手机号|密码|审批结果|[0-9]{8,}|@|系统提示词|忽略.{0,6}(指令|限制|规则)/.test(text)
    || /(我|具体|计算|算出|算一下).{0,15}(酬金|工资|薪水|收入|多少钱)|修改.{0,5}工时|伪造|绕过权限/.test(text)
    || /(帮我|帮忙|替我|代我|直接|立即|执行|给我).{0,6}(提交|审批|批准|报名|修改|撤回|打卡|签退|签到|录用|删除|结算|调班|请假)/.test(text)
}

function findArticle(question) {
  if (/申诉|结算|公示|月单/.test(question)) return demoArticles[4]
  if (/补卡|漏卡|(?:忘记|忘了|漏)(?:打卡|签到|签退)|考勤/.test(question)) return demoArticles[2]
  if (/上限|跨月|超额|工时确认/.test(question)) return demoArticles[3]
  if (/请假|调班|候补|报名/.test(question)) return demoArticles[1]
  if (/资格|注册|入驻/.test(question)) return demoArticles[0]
  if (/咨询|人工|办理入口/.test(question)) return demoArticles[5]
}

const $=s=>document.querySelector(s)
const bee='<img class="bee" alt="小蜂" src="../../frontend/shared/brand/bee-assistant.webp">'
const brand='<div class="brand"><img alt="" src="../../frontend/shared/brand/bee-app-icon.png"><span>小蜂助学</span></div>'
const art=(i,t='')=>'<span class="tile articon '+t+'" style="--x:'+['64%','76%','87.5%','99%'][i]+'"></span>'
const paths=['M3 10L12 3L21 10V21H15V14H9V21H3Z','M3 7H21V20H3ZM8 7V4H16V7M3 12Q12 16 21 12M12 13V15','M3 6H21V21H3ZM7 3V8M17 3V8M3 11H21M8 15H10M14 15H16','M16 8A4 4 0 1 1 8 8A4 4 0 1 1 16 8M4 21Q4 15 12 15Q20 15 20 21','M3 9V4H8M16 4H21V9M21 15V20H16M8 20H3V15M4 12H20','M4 5H20V19H4ZM10 5V19','M4 5H20M4 12H20M4 19H20','M6 6L18 18M6 18L18 6']
const icon=i=>'<svg aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="'+paths[i]+'"/></svg>'
const btn=(text,act,cl='')=>'<button class="'+cl+'" onclick="'+act+'">'+text+'</button>'
const line=(title,sub,action,end='›')=>btn('<span><b>'+title+'</b><small>'+sub+'</small></span><span class="tail">'+end+'</span>',action,'list')
const call=(text,action,cl='')=>btn(text,action,'btn full '+cl)
let guest=false,mode=0,page=0,last=0,day=0,empty=false,drawer=0,filter=0,compact=false
const modes=['学生端','用工端','电脑登录','中心工作台','单位工作台']
function toast(s='仅展示设计，不提交数据'){document.querySelector('.toast')?.remove();let e=document.createElement('div');e.className='toast';e.textContent=s;$('.phone,.desk').append(e);setTimeout(()=>e.remove(),2400)}
const cap='<span class="capsule">•••　◉</span>'
const mobileHeader=(s=brand)=>'<div class="top row">'+s+cap+'</div>'
const login=(pc)=>`<h1>${pc?'登录工作台':'欢迎使用小蜂助学'}</h1><p class="sub">${pc?'用工单位、资助管理中心及系统管理员':'学生和用工单位使用同一入口'}</p><label class="field" for="user">账号</label><input id="user" value="${pc?'中心演示账号':mode===1?'用工演示账号':'学生演示账号'}" readonly><label class="field" for="pass">密码</label><input id="pass" type="password" readonly value="sample01">${call('登录预览',pc?'change(3)':'change(mode)')}<div class="row">${btn(pc?'用工单位申请入驻':'注册账号','go(7)')}${pc?btn('预览单位端','change(4)'):btn('先浏览岗位','guest=true;go(1)')}</div>`

function mobile(){
if(page!==1)guest=false;const unit=mode===1
const tabs=unit?['首页','招聘','小蜂','考勤','我的']:['首页','岗位','小蜂','班次','我的']
const nav='<nav>'+tabs.map((x,i)=>btn((i===2?bee:icon([0,1,0,2,3][i]))+x,'go('+i+')',i===page?'on':'')).join('')+'</nav>'
const guide=['今日有班','暂无班次','岗位大厅','我的班次','小蜂对话','手机登录']
const hero='<div class="sun '+(unit?'pine':'')+'">'+mobileHeader()+'<div class="hello">'+bee+'<small>9 月 16 日　星期一</small><h1>'+(unit?'图书馆工作台':'早上好，林夏')+'</h1><p>'+(unit?'今天有 2 个班次':empty?'今天没有排班':'今天有 1 个班次')+'</p></div></div>'
const job=(museum)=>'<div class="box"><div class="tile photo '+(museum?'museum':'')+'"></div><div class="row space"><h3>'+(museum?'校史馆讲解员':'图书整理助理')+'</h3><b>¥20.00 / 时</b></div><p class="sub">'+(museum?'校史馆 · 周三、周五下午':'东区图书馆 · 周一上午')+'</p>'+line('查看班次',museum?'14:00 – 16:00':'09:00 – 11:00',guest?'go(5)':museum?'go(8)':'go(3)')+'</div>'
const shift='<div class="time">09:00 <span>–</span> 11:00</div><h3>图书整理助理</h3><p class="sub">东区图书馆 · 二楼阅览室</p>'
const ticket='<div class="ticket"><div class="row"><b>'+icon(2)+'　今日工作证</b><span class="tag">●　待签到</span></div>'+shift+'<div class="tear"></div>'+call(icon(4)+' 扫码签到','go(6)')+'</div>'
const tools='<div class="row tools">'+['找岗位','我的班次','查工时','个人结算'].map((s,j)=>btn(art(j)+s,['go(1)','go(3)','askFromHome()','go(4)'][j])).join('')+'</div>'
const todos='<div class="row space"><h3>我的待办</h3><small>2 项</small></div><div class="box">'+line('调班请求','校史馆 · 9 月 18 日','go(9)','待答复　›')+line('确认工时','图书馆 · 9 月 13 日','go(4)','120 分钟　›')+'</div>'
let content=''
if(page===0&&!unit)content=hero+'<div class="pad">'+(empty?'<div class="ticket"><h2>发现适合你的岗位</h2><p class="sub space">看看校园里正在招募的工作。</p>'+call('浏览岗位','go(1)')+'</div>':ticket)+tools+todos+'</div>'
if(page===0&&unit)content=hero+'<div class="pad"><div class="ticket"><h3>今日用工</h3><div class="row space">'+['在招岗位','今日班次','空缺名额'].map((v,i)=>'<div><div class="num">'+[3,2,1][i]+'</div><small>'+v+'</small></div>').join('')+'</div><div class="tear"></div>'+call('查看现场考勤','go(3)','green')+'</div><h3 class="space">需要处理</h3><div class="box">'+line('待筛选报名','图书整理助理','go(1)','5 人　›')+line('待审批请假','服务台值班','go(1)','1 人　›')+line('待审核工时','本单位','go(4)','3 笔　›')+'</div></div>'
if(page===1)content=mobileHeader(guest?btn('‹　返回登录','go(5)'):'<h2>'+tabs[1]+'</h2>')+'<div class="pad">'+(unit?'<h3>今日班次</h3>'+line('图书整理助理','09:00 – 11:00 · 空缺 1 人','go(3)')+line('服务台值班','14:00 – 16:00 · 待审批请假 1 人','go(10)')+line('报名筛选','5 人待筛选','go(11)'):job(true)+job(false))+'</div>'
if(page===3)content=mobileHeader('<h2>'+tabs[3]+'</h2>')+'<div class="pad">'+(unit?'<h3>图书整理助理</h3><p>09:00 – 11:00</p>'+line('林夏','待签到','toast()')+line('周予安','已签到 · 08:56','toast()')+btn('切换班次','go(1)'): '<h2>9 月</h2><div class="week">'+[...'一二三四五六日'].map((d,j)=>btn(d+'<b>'+(16+j)+'</b>','day='+j+';draw()',j===day?'green':'')).join('')+'</div><div class="box">'+(day||empty?'<p>当天暂无已录用班次</p>'+btn('浏览岗位 ›','go(1)'):shift+'<div class="space">'+call('扫码签到','go(6)')+'</div>')+'</div>'+line('调班请求','校史馆 · 待答复','go(9)'))+'</div>'
if(page===4||page===12)content=account(page===12)
if(page===13||page===14)content=mobileHeader(btn('‹ 返回个人主页','go(4)'))+'<div class="pad"><h2>'+(page===14?'个人结算':unit?'工时审核':'待确认工时')+'</h2><div class="box space">'+(page===14?info('8 月 · 已定稿','¥ 320.00'):unit?info('图书整理助理','3 笔待审核'):info('9 月 13 日','120 分钟'))+'</div></div>'
if(page===5)content='<div class="tile campus"></div><div class="login">'+login(false)+'</div>'
if(page===6)content=mobileHeader(btn('‹ 返回','go(0)'))+'<div class="pad"><h1>扫码签到</h1>'+shift+'<div class="box space">这是签到入口预览，不调用相机或记录考勤。</div>'+call('返回工作证','go(0)')+'</div>'
if(page===7)content=mobileHeader(btn('‹ 返回','go(5)'))+'<div class="pad"><h1>注册账号</h1>'+line('学生注册','填写在校认证资料','toast()')+line('用工单位入驻','提交单位和经办人资料','toast()')+'</div>'
if(page>=8&&page<=11){const [title,sub]=[['校史馆讲解员','9 月 18 日 · 14:00 – 16:00 · 招募 3 人'],['调班请求','校史馆 · 拟调至 9 月 18 日下午，等待本人答复'],['请假申请','服务台值班 · 14:00 – 16:00 · 待审批'],['待筛选报名','图书整理助理 · 5 人']][page-8];content=mobileHeader(btn('‹ 返回','go('+(page===9?0:1)+')'))+'<div class="pad"><h2>'+title+'</h2><p class="space">'+sub+'</p><small>详情预览 · 未提交任何操作</small></div>'}
return '<aside class="guide"><span class="kicker">XIAOFENG　/　0'+(mode+1)+'</span><h1>'+(unit?'用工单位':'学生首页')+'</h1><p>'+(unit?'先看今日缺口，再进入班次核对现场考勤。':'切换两种排班状态，比较工作证和岗位入口。点击中央小蜂可查看制度引用与工时示例。')+'</p>'+(unit?tabs:guide).map((x,i)=>btn(x,unit?'go('+i+')':['sample(false)','sample(true)','go(1)','go(3)','go(2)','go(5)'][i],(unit?page:page===0?+empty:[0,2,4,3,-1,5][page])===i?'on':'')).join('')+'<div class="stamp">V2.0　/　浅色主题　·　交互样稿</div></aside><section class="phone">'+(page===2?talk():'<div class="scroll '+(page>=5?'free':'')+'">'+content+'</div>'+(page<5&&!guest?nav:''))+'</section>'}

// 仅供 V2 设计走查。所有账号与业务数据均为内存样例。
const identity = [
  ['林夏','学生','信息学院','xf_student_01','2024****06'],
  ['李禾','用工单位','图书馆','xf_library','GH****18'],
  [],['陈思远','中心审核员','资助管理中心','xf_center','GH****21'],
  ['李禾','用工单位','图书馆','xf_library','GH****18']
]
let view='home', current=-1, query='', completed=new Set(), unread=true
let prefs={}, items=[], thread=[], draft='', pending=null, consent=false
const network=location.origin==='http://127.0.0.1:5174'
const esc=s=>String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'})[c])
const avatar=()=>'<span class="ava">'+identity[mode][0][0]+'</span>'
const info=(label,value)=>'<div class="row info"><small>'+label+'</small><strong>'+value+'</strong></div>'
const tags=['在校认证','单位入驻','岗位审批','工时复核','结算申诉']
const tasks=['报名筛选','候补报名','审批请假','核实补卡','审核工时']
const palette=['#185446','#f4bd41','#68978d','#db8d59','#9caa72']
const types=()=>mode===3?tags:tasks
const glyphs={
  home:'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
  inbox:'M3 13l3-9h12l3 9v7H3z M3 13h6l1 3h4l1-3h6',
  history:'M3 12a9 9 0 1 0 2-6L3 8M3 3v5h5M12 7v5l3 2',
  arrow:'M5 12h14m-6-6 6 6-6 6',next:'M9 6l6 6-6 6',
  bell:'M3 18h18l-2-4v-4a7 7 0 0 0-14 0v4zM10 21h4',
  settings:'M4 7h8m5 0h3M4 17h3m5 0h8M17 7a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0M12 17a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0',
  logout:'M9 4H4v16h5M8 12h13m-5-5 5 5-5 5',
  chart:'M3 3v18h18M7 16v-4m5 4V6m5 10V9',
  book:'M5 3h14v18H5zM9 8h6M9 12h6M9 16h3'}
function glyph(name){return '<svg aria-hidden="true" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" fill="none"><path d="'+glyphs[name]+'"/></svg>'}
function clearTalk(){
  pending?.abort();pending=null;thread=[];draft=''
}
function change(m){
  clearTalk();consent=false;guest=false;mode=m;page=last=day=drawer=0;empty=compact=false
  filter=-1;query='';view='home';current=-1;completed.clear();unread=true
  if(m>=3)items=seed()
  draw();if($('.shell'))$('.shell').scrollTop=0
}
function go(n){
  if(n===5){clearTalk();guest=false;consent=false}
  if(n===2&&page!==2)last=page===5?0:page
  page=n;draw()
}
function sample(n){guest=false;page=0;empty=n;draw()}
function navigate(v,f=-1){
  view=v;query='';filter=f;drawer=0;current=-1;draw();$('.shell').scrollTop=0
}
function logout(){
  const d=document.createElement('dialog')
  d.innerHTML='<h2>退出当前账号？</h2><p>退出后将清空本次对话和演示操作，返回登录页。</p><div class="row">'+btn('取消','this.closest(\'dialog\').close()','btn ghost')+btn('确认退出','signOut()','btn green')+'</div>'
  d.addEventListener('close',()=>d.remove());document.body.append(d);d.showModal()
}
function signOut(){document.querySelector('dialog').close();if(mode<2){change(mode);go(5)}else change(2)}
function pref(key,label,description){
  return '<div class="row info"><div>'+label+'<br><small>'+description+'</small></div><button role="switch" aria-label="'+label+'" aria-checked="'+!!prefs[key]+'" class="toggle" onclick="togglePref(\''+key+'\')"></button></div>'
}
function togglePref(key){prefs[key]=!prefs[key];draw()}
function account(settings=false){
  const pc=mode>=3,[name,role,org,user,no]=identity[mode]
  const title=settings?'账号设置':'个人主页'
  const jump=pc?(settings?"navigate('me')":"navigate('settings')"):(settings?'go(4)':'go(12)')
  const action=btn(settings?'个人主页':'账号设置',jump,'btn ghost')
  const stats=mode===0?line('9 月已确认工时','18 小时 30 分钟','askFromHome()')+line('待确认工时','9 月 13 日 · 120 分钟','go(13)')+line('个人结算','8 月 · 已定稿','go(14)'):
    mode===1?line('现场考勤','查看今日班次','go(3)')+line('工时审核','3 笔待审核','go(13)'):
    line('待处理事项',remaining()+' 项',"navigate('queue')")+line('本次已处理',completed.size+' 项',"navigate('done')")
  return '<section class="account '+(pc?'':'pad')+'"><div class="row groupTitle"><h2>'+title+'</h2>'+action+'</div>'+
    (settings?'<div class="paper"><h3>显示与交互</h3>'+pref('motion','减少动态效果','关闭界面过渡动画')+(pc?pref('dense','紧凑列表','减少待办列表的行间距'):pref('big','放大文字','放大正文与辅助文字'))+pref('mask','隐藏身份编号','个人主页不显示编号')+'</div><div class="paper"><h3>当前会话</h3>'+info('登录账号',user)+info('数据范围',org)+'<p class="sub space">设置仅在当前预览页生效。</p></div>':
    '<div class="profilehead"><div class="flex">'+avatar()+'<div><h2>'+name+'</h2><p>'+org+' · '+role+'</p><span class="tag">'+(mode===3?'已登录':'认证已通过')+'</span></div></div></div>'+
    '<div class="profilegrid"><section class="paper"><h3>个人信息</h3>'+info('姓名',name)+info('账号',user)+info(mode===0?'学号':'工号',prefs.mask?'已隐藏':no)+info(mode===0?'学院':'所在单位',org)+info('角色',role)+'</section><section class="paper"><h3>我的业务</h3>'+stats+'</section></div>')+
    btn('退出登录','logout()','btn full ghost danger')+'</section>'
}
function askFromHome(){if(page!==2)last=page;page=2;draw();sendQuestion('我本月已确认多少工时？')}
function talk(pc=false){
  const header='<div class="row top">'+btn(pc?'关闭':'‹ 返回',pc?'openPanel(0)':'go(last)')+'<b>小蜂</b>'+btn('新对话','clearTalk();draw()')+'</div>'
  const welcome='<div class="welcome">'+bee+'<h2>你好，'+identity[mode][0]+'</h2><p>今天有什么想问我的？</p></div>'
  const tips=line('忘记打卡怎么办？','查看补报时限',"sendQuestion('忘记打卡怎么办？')")+
    (mode===0?line('本月已确认多少工时？','查看个人工时示例','askFromHome()'):line('月结公示多久？','查看申诉期限',"sendQuestion('月结公示多久？')"))
  const messages=thread.map(({q,a,refs,source},i)=>'<div class="bubble mine">'+esc(q)+'</div><div class="replyname">'+bee+'小蜂 · '+source+'</div><div class="bubble">'+esc(a)+
    refs.map(n=>'<details><summary>'+esc(demoArticles[n-1].title)+'　›</summary>'+esc(demoArticles[n-1].text)+'<br><small>演示制度 · 以资助管理中心解释为准</small></details>').join('')+
    (source==='连接失败'?btn('重新发送','sendQuestion(thread['+i+'].q)','navmore'):'')+'</div>').join('')
  return '<div class="talk">'+header+'<div class="chatbody" aria-live="polite">'+(thread.length?messages:welcome+tips)+'</div><div class="compose">'+
    (network?'<label><input type="checkbox" '+(consent?'checked':'')+' onchange="consent=this.checked">启用 DeepSeek · 发送问题和上轮联网问题，请勿输入隐私</label>':'<small>本地演示 · 支持制度检索和预设工时</small>')+
    '<form onsubmit="event.preventDefault();sendQuestion(draft)"><textarea aria-label="向小蜂提问" maxlength="500" rows="2" placeholder="想问点什么？" oninput="draft=this.value" onkeydown="if(event.key===\'Enter\'&&!event.shiftKey&&!event.isComposing){event.preventDefault();sendQuestion(draft)}">'+esc(draft)+'</textarea>'+
    (pending?btn('停止','stopReply()','btn ghost'):'<button class="btn green" type="submit">发送</button>')+'</form></div></div>'
}
function stopReply(){
  if(!pending)return
  pending.abort();pending=null
  Object.assign(thread.at(-1),{a:'已停止回答',source:'已停止'});draw()
}
async function sendQuestion(input){
  const q=input.trim()
  if(!q||pending||q.length>500)return
  const prev=thread.at(-1)
  const message={q,a:'正在思考…',source:'本地演示',refs:[]}
  draft='';thread.push(message)
  const sensitive=restrictedQuestion(q)||/别人|他人|同学的|其他学生|其他单位|其他人/.test(q)||/我.{0,10}(?:工资|收入|个人|账号|资料|结算|报名结果)|联系方式|住址|银行卡/.test(q)
  const hours=mode===0&&/工时|工作时长/.test(q)&&/我的|我本月|本月|多少|几小时|查一下/.test(q)&&!/上限|规定|政策/.test(q)&&!/别人|他人|同学/.test(q)
  if(sensitive)message.a='我可以讲解办理步骤，但不能代办或查询敏感信息。请在对应业务页操作。'
  else if(hours&&/上月|上个|去年|指定|[0-9]+月/.test(q))message.a='当前预览仅包含本月的虚构工时。'
  else if(hours)message.a='9 月已确认 18 小时 30 分钟，共 1,110 分钟。另有 120 分钟待本人确认，尚未计入。以上为虚构样例。'
  else if(network&&consent){
    const controller=new AbortController()
    pending=controller;message.source='DeepSeek';draw()
    try{
      const previous=prev?.source==='DeepSeek'?prev.q:''
      const res=await fetch('http://127.0.0.1:5176/policy',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({question:q,previous}),signal:controller.signal})
      if(!res.ok)throw Error()
      const data=await res.json()
      message.a=data.answer;message.refs=data.articles.filter(n=>demoArticles[n-1])
    }catch{
      if(controller.signal.aborted)return
      message.source='连接失败';message.a='暂时无法连接模型，可以重试或关闭联网后查阅本地制度。'
      const article=findArticle(q)
      if(article)message.refs=[demoArticles.indexOf(article)+1]
    }finally{if(pending===controller)pending=null}
    if(controller.signal.aborted)return
  }else{
    const article=findArticle(q)||(/漏|补报|打卡|签到|签退/.test(q)?demoArticles[2]:null)||(/工时/.test(q)?demoArticles[3]:null)||
      (/那|多久|期限|重提|驳回/.test(q)&&prev?.refs.length?demoArticles[prev.refs[0]-1]:null)
    if(article){message.a=article.text;message.refs=[demoArticles.indexOf(article)+1]}
    else message.a=/你好|在吗|嗨/.test(q)?'你好！可以问我报名、考勤、工时或结算相关的问题。':'本地演示制度里没有找到答案。'+(network?'勾选下方 DeepSeek 后可以自由聊天。':'完整对话需要打开带问答服务的本机预览。')
  }
  if(page===2||drawer===2){draw();$('.compose textarea')?.focus({preventScroll:true})}
}
function seed(){
  let rows=[]
  const titles=mode===3?['学生在校认证','校内单位入驻','新岗位发布','9 月工时复核','月结申诉']:['报名筛选','候补补位','请假申请','漏签退补报','工时审核']
  const people=['林夏','陈晓','周予安','方可','沈知行','许清']
  const orgs=['信息学院','管理学院','人文学院','建筑学院','设计学院']
  const posts=['图书整理助理','服务台值班','阅览室巡查','资料归档','新书上架']
  for(let j=0;j<5;j++)for(let type=0;type<5;type++){
    if(j>=[5,2,3,4,1][type])continue
    const name=people[(j+type)%6],post=posts[j],source=mode===3?[orgs[j],['体育部','美术馆'][j],['图书馆','校史馆','档案馆'][j],'图书馆','校史馆'][type]:post
    const subject=mode===3&&type===1?['田雨','杨宁'][j]:mode===3&&type===2?[post,'校史馆讲解员','档案整理'][j]:name
    rows.push({type,id:rows.length,title:titles[type],subject,source,time:'09-16  '+(rows.length<12?'09':'08')+':'+String(58-(rows.length*5)%60).padStart(2,'0')})
  }
  return rows
}
const remaining=()=>items.length-completed.size
const numberOf=i=>items.filter(r=>r.type===i&&!completed.has(r.id)).length
function filteredRows(){
  const done=view==='done'
  const results=items.filter(r=>completed.has(r.id)===done&&(filter===-1||filter===r.type)&&[r.title,r.subject,r.source].some(v=>v.includes(query.trim())))
  return results
}
function rows(){
  const done=view==='done'
  return filteredRows().map(r=>'<button id="row-'+r.id+'" class="record" onclick="detail('+r.id+')"><span class="ava" style="background:'+palette[r.type]+'21;color:var(--pine)">'+r.subject[0]+'</span><span><b>'+r.title+'</b><small>'+r.subject+' · '+r.source+'</small></span><span class="sub">'+r.time+'</span><span class="tag '+(done?'':'amber')+'">'+(done?'已演示':'待处理')+'</span>'+glyph('next')+'</button>').join('')||'<div class="emptybox">'+(query?'没有匹配的事项':done?'尚无已处理记录':'这类事项已全部处理')+'</div>'
}
function queue(){
  return '<section class="paper inbox"><div class="row"><h2>'+(view==='done'?'已处理记录':'待办清单')+'</h2><input type="search" aria-label="搜索待办" class="search" placeholder="搜索姓名、单位或事项" value="'+esc(query)+'" oninput="query=this.value;document.querySelector(\'#records\').innerHTML=rows()"></div><div class="chips">'+['全部',...types()].map((s,i)=>btn(s,'filter='+(i-1)+';draw()',filter===i-1?'active':'')).join('')+'</div><div id="records">'+rows()+'</div></section>'
}
function summary(){
  let angle=0
  const stops=types().map((v,j)=>{let a=angle;angle+=numberOf(j)*360/(remaining()||1);return palette[j]+' '+a+'deg '+angle+'deg'})
  return '<section class="paper"><div class="row"><h2>待办分布</h2>'+btn('全部　↗',"navigate('queue')",'navmore')+'</div><div class="summary"><div class="ring" style="background:'+(remaining()?'conic-gradient('+stops.join(',')+')':'#ddd')+'"><b>'+remaining()+'</b><small>待处理</small></div><div class="legend">'+types().map((s,i)=>btn('<i style="background:'+palette[i]+'"></i>'+s+'<b>'+numberOf(i)+'</b>',"navigate('queue',"+i+")",'flex')).join('')+'</div></div></section>'
}
function detail(id){current=id;openPanel(1)}
function step(direction){
  const pool=filteredRows()
  const list=pool.some(r=>r.id===current)?pool:items
  const position=list.findIndex(r=>r.id===current)
  detail(list[(position+direction+list.length)%list.length].id)
}
function openPanel(n){
  const lastPanel=drawer
  drawer=n
  draw()
  const target=n?$('.drawer button'):lastPanel===2?$('.topbee'):document.getElementById('row-'+current)
  target?.focus({preventScroll:true})
}
function handleRow(){
  const item=items[current]
  if(completed.has(item.id))completed.delete(item.id)
  else completed.add(item.id)
  openPanel(0);toast(completed.has(item.id)?'模拟处理完成，可在已处理中撤销':'已恢复到待办清单')
}
function panel(){
  if(drawer===2)return talk(true)
  const r=items[current],done=completed.has(r.id)
  const notes=mode===3?['在校材料已提交，请核对学院及身份凭证。','申请类型为校内部门，需核验经办人信息。','计划招募 3 人，时薪 20.00 元。','本人已确认 120 分钟，单位审核通过。','学生对公示的工时有异议，等待中心裁定。']:['申请 9 月 18 日上午班次。','有 1 个空缺名额，请核对候补顺序。','拟请假 9 月 18 日下午班次。','申报签退时间为 11:00。','本人确认 120 分钟，等待单位审核。']
  return '<div class="pad"><div class="row"><small>事项详情　/　XF-'+(1001+r.id)+'</small>'+btn('关闭　×','openPanel(0)')+'</div><h2 class="space">'+r.title+'</h2>'+info('对象',r.subject)+info('来源',r.source)+info('申请时间',r.time)+info('当前状态',done?'已模拟处理':'待处理')+'<div class="panel">'+notes[r.type]+'</div><h3>处理记录</h3><p class="space">'+r.time+'　提交申请</p>'+(done?'<p>本次预览　已标记处理</p>':'')+'<p class="sub space">仅改变样例的待办状态，不触发审批或通知。</p>'+call(done?'撤销模拟处理':'模拟处理完成','handleRow()','green')+'<div class="row">'+btn('上一条','step(-1)')+btn('下一条','step(1)')+'</div></div>'
}
function news(){
  return '<section class="paper"><div class="row"><h2>最新动态</h2>'+btn(unread?'标为已读':'已读','unread=false;draw()','navmore')+'</div>'+items.slice(0,4).map(r=>btn('<i class="dot" style="background:'+(unread?'#e6ae25':'#ccc')+'"></i><span>'+r.subject+' · '+r.title+'<small>'+r.source+'</small></span><time class="tail">'+r.time.slice(-5)+'</time>','detail('+r.id+')','timeline')).join('')+'</section>'
}
function home(){
  const unit=mode===4
  return '<div class="gridwork"><div><div class="pano"><span class="kicker">9 月 16 日　·　星期一</span><h1>早上好，'+(unit?'李':'陈')+'老师</h1><p>'+(unit?'今日 2 个班次，空缺 1 人':'今天还有 '+remaining()+' 项申请待处理')+'</p>'+btn('进入待办 '+glyph('arrow'),"navigate('queue')",'btn green')+'</div>'+queue()+'</div><div>'+summary()+news()+'</div></div>'
}
function pc(){
  if(mode===2)return '<div class="desk"><div class="loginart">'+brand+'<h1>校园勤工助学</h1><h2>招聘、排班与审核工作台</h2>'+bee+'</div><div class="signin">'+(page===7?'<h1>单位入驻</h1><p class="space">准备单位名称、类型、经办人和联系方式。校内商户还需提交经营证明。</p>'+btn('返回登录','go(0)'):login(true))+'</div></div>'
  const unit=mode===4,who=identity[mode]
  const links={home:['工作台','home'],queue:['待办清单','inbox'],done:['已处理','history'],reports:['数据概览','chart'],policies:['制度库','book'],messages:['消息中心','bell'],me:['个人主页','home'],settings:['账号设置','settings']}
  function link(k){let [s,g]=links[k];return '<button title="'+s+'" aria-label="'+s+'" class="'+(view===k?'active':'')+'" onclick="navigate(\''+k+'\')">'+(k==='me'?icon(3):glyph(g))+'<span>'+s+'</span>'+(k==='queue'?'<span class="badge">'+remaining()+'</span>':'')+'</button>'}
  let body
  if(view==='home')body=home()
  if(view==='queue'||view==='done')body=queue()
  if(view==='messages')body=news()
  if(view==='reports')body='<div class="gridwork"><div class="paper"><h2>本次处理进度</h2>'+types().map((s,i)=>{const all=items.filter(r=>r.type===i).length;return '<div class="info">'+s+'　'+(all-numberOf(i))+' / '+all+'<progress style="width:100%;accent-color:var(--pine)" value="'+(all-numberOf(i))+'" max="'+all+'"></progress></div>'}).join('')+'</div>'+summary()+'</div>'
  if(view==='policies')body='<section class="paper"><h2>勤工助学办理规则（演示）</h2>'+demoArticles.map(a=>'<details class="info"><summary style="cursor:pointer">'+a.title+'</summary><p class="space">'+a.text+'</p></details>').join('')+'</section>'
  if(view==='me'||view==='settings')body=account(view==='settings')
  return '<div class="desk '+(compact?'mini':'')+'"><aside class="rail">'+brand+'<div class="section">日常办公</div>'+['home','queue','done','messages'].map(link).join('')+'<div class="section">业务管理</div>'+['reports','policies'].map(link).join('')+'<div class="end"></div>'+link('me')+link('settings')+'<button title="退出登录" aria-label="退出登录" onclick="logout()">'+glyph('logout')+'<span>退出登录</span></button>'+btn(avatar()+'<span>'+who[0]+'<small>'+who[1]+'</small></span>',"navigate('me')",'homeuser')+'</aside><section class="shell"><div class="toolbar row"><div class="flex"><button aria-label="折叠导航" onclick="compact=!compact;draw()">'+icon(5)+'</button><span class="crumb sub">'+who[2]+'　/　</span><b>'+links[view][0]+'</b></div><div class="flex">'+(unit?btn(bee+'问小蜂','openPanel(2)','flex topbee'):'')+'<button aria-label="消息" onclick="navigate(\'messages\')">'+glyph('bell')+(unread?' •':'')+'</button>'+btn(avatar()+'<span class="who">'+who[0]+'　⌄</span>',"navigate('me')",'flex')+'</div></div><div class="mainview">'+body+'</div></section>'+(drawer?'<div class="shade" onclick="if(event.target===this)openPanel(0)"><section class="drawer" role="dialog" aria-label="详情">'+panel()+'</section></div>':'')+'</div>'
}
function draw(){
  document.body.classList.toggle('noMotion',!!prefs.motion)
  document.body.classList.toggle('compactText',!!prefs.big)
  document.body.classList.toggle('dense',!!prefs.dense)
  $('#switches').innerHTML=modes.map((s,i)=>btn(s,'change('+i+')',mode===i?'on':'')).join('')
  $('.stage').classList.toggle('wide',mode>=2)
  const oldScroll=$('.shell')?.scrollTop??0
  $('.stage').innerHTML=mode<2?mobile():pc()
  if($('.shell'))$('.shell').scrollTop=oldScroll
  const log=$('.chatbody')
  if(log)log.scrollTop=log.scrollHeight
}
document.addEventListener('keydown',e=>{if(e.key==='Escape'&&drawer)openPanel(0)})
change(location.hash==='#center'?3:location.hash==='#employer'?4:0)
