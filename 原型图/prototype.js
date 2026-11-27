"use strict";
const presets = {
  student:["手机 · 学生林夏","学生","林夏","H5"], peer:["手机 · 候补周宁","学生","周宁","H5"],
  field:["手机 · 用工方","用工方","美禾食堂","H5"], employer:["电脑 · 用工方","用工方","美禾食堂","PC"],
  center:["电脑 · 管理中心","资助管理中心","资助管理中心","PC"], admin:["电脑 · 管理员","系统管理员","系统管理员","PC"]
};
const menus={student:["首页","岗位","我的班次","我的"],peer:["首页","岗位","我的班次","我的"],field:["工作台","报名与候补","现场考勤","事务"],employer:["工作台","岗位管理","班次与排班","报名与候补","请假与调班","现场考勤","工时审核","本单位结算"],center:["审核工作台","资格审核","岗位审批","工时复核","结算与公示","申诉与调整","档案与报表","制度与帮助","业务规则"],admin:["系统工作台","账号管理","角色与权限","基础数据","操作日志","运行与维护"]};
const studentRoles=["student","peer"], employerRoles=["field","employer"];
const storageKey="xf-campus-prototype-v1";
const unit="美禾食堂";
const seed=()=>({
 jobs:[{id:1,title:"午餐服务助理",place:"一食堂 · 东区窗口",rate:20,status:"已发布",desc:"协助分餐、整理餐台和维持取餐秩序。可按天报名。",sub:0},{id:2,title:"晚餐服务助理",place:"一食堂 · 东区窗口",rate:22,status:"待审批",desc:"晚餐高峰协助取餐，每班完成后补贴 5 元。",sub:5}],
 shifts:[{id:1,job:1,date:"2026-11-27",label:"周五",start:"11:30",end:"13:00",quota:1},{id:2,job:1,date:"2026-11-28",label:"周六",start:"11:30",end:"13:00",quota:1},{id:3,job:1,date:"2026-11-29",label:"周日",start:"11:30",end:"13:00",quota:2},{id:4,job:2,date:"2026-11-29",label:"周日",start:"17:00",end:"18:30",quota:2}],
 apps:[{who:"林夏",sid:1,status:"已录用"},{who:"周宁",sid:2,status:"候补中"}],
 regs:[],attendance:{},hours:{},bills:{},appeals:[],moves:[],notices:[],logs:[],limit:40,days:3,ai:true,disabled:[],dict:["校内商户","学校用工部门"],docs:["勤工助学操作说明（演示版）"]
});
let db;try{db=JSON.parse(localStorage.getItem(storageKey))}catch{}db=migrate(db?.jobs?db:seed());
const h=value=>String(value??"").replace(/[&<>"']/g,ch=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[ch]));
const $=s=>document.querySelector(s);
let who="student",page="首页",tab="",focusJob=1,auth="",registerType="学生",feedback,custom=null;
let authChannel="H5";
let filters={};
const person=()=>custom?.name??presets[who][2],mobile=()=>presets[who][3]==="H5",isStudent=()=>studentRoles.includes(who);
const btn=(label,action,arg="",variant="btn")=>'<button type="button" class="'+variant+'" data-action="'+h(action)+'" data-arg="'+h(arg)+'">'+h(label)+'</button>';
const go=(label,target)=>btn(label,"page",target,"secondary");
const tag=(label,warm=false)=>'<span class="tag'+(warm?" warm":"")+'">'+h(label)+'</span>';
const card=(title,body="",foot="")=>'<article class="card"><h3>'+h(title)+'</h3>'+body+(foot?'<div class="actions">'+foot+'</div>':"")+'</article>';
const para=t=>'<p>'+h(t)+'</p>', heading=t=>'<h2 class="section">'+h(t)+'</h2>';
const empty=t=>'<p class="hint">'+h(t)+'</p>';
const metrics=items=>'<div class="metrics">'+items.map(([k,v])=>'<div class="metric"><small>'+h(k)+'</small><strong>'+h(v)+'</strong></div>').join("")+'</div>';
const hero=(k,t,b,f="")=>'<section class="hero"><small>'+h(k)+'</small><h2>'+h(t)+'</h2><p>'+h(b)+'</p>'+f+'</section>';
const table=(headers,rows)=>'<div class="scroll"><table><thead><tr>'+headers.map(x=>'<th>'+h(x)+'</th>').join("")+'</tr></thead><tbody>'+rows.map(r=>'<tr>'+r.map(x=>'<td>'+h(x)+'</td>').join("")+'</tr>').join("")+'</tbody></table></div>';
const field=(label,key,type="text",value="",opt="required")=>'<label class="field">'+h(label)+'<input name="'+h(key)+'" type="'+h(type)+'" value="'+h(value)+'" '+opt+'></label>';
const select=(label,key,options,current="")=>'<label class="field">'+h(label)+'<select name="'+h(key)+'">'+options.map(([v,l])=>'<option value="'+h(v)+'"'+(String(v)===String(current)?' selected':'')+'>'+h(l)+'</option>').join("")+'</select></label>';
const check=(name,v,label)=>'<label class="check"><input type="checkbox" name="'+h(name)+'" value="'+h(v)+'">'+h(label)+'</label>';
const actives=working;
const textarea=(label,key,value="",opt="required")=>'<label class="field">'+h(label)+'<textarea rows="3" name="'+h(key)+'" '+opt+'>'+h(value)+'</textarea></label>';
const submit=(label)=>'<button class="btn">'+h(label)+'</button>';
const filterForm=(fields)=>'<form id="filterForm" class="filter">'+fields+submit("筛选")+btn("清除","clearFilters","","secondary")+'</form>';
const roleKey=()=>presets[who][1];
const allowedPage=target=>!(db.permissions[roleKey()]?.hidden||[]).includes(target) || (who==="admin"&&target==="角色与权限");
const sh=id=>db.shifts.find(s=>s.id===Number(id)), job=id=>db.jobs.find(j=>j.id===Number(id));
const akey=(app)=>db.apps.indexOf(app), occupied=s=>db.apps.filter(a=>a.sid===s.id&&actives.includes(a.status)).length;
const info=s=>s.date.slice(5).replace("-","/")+" "+s.label+" · "+s.start+"–"+s.end;
const conflicts=(name,s,ignore=0)=>db.apps.some(a=>{const t=sh(a.sid);return a.who===name&&actives.includes(a.status)&&t.id!==ignore&&t.id!==s.id&&!t.cancel&&t.date===s.date&&t.start<s.end&&t.end>s.start});
const record=(who,text,page="",arg="")=>db.notices.unshift({who,text,page,arg,at:db.clock});
function save(msg){if(msg)db.logs.unshift([person(),msg,db.clock,roleKey()]);try{localStorage.setItem(storageKey,JSON.stringify(db))}catch{} render();if(msg)say(msg)}
function say(msg){$("#toast").textContent=msg;clearTimeout(feedback);feedback=setTimeout(()=>$("#toast").textContent="",3000)}
function showPage(p){if(!allowedPage(p))return say("该页面未授权");page=p;tab="";filters={};render();window.scrollTo(0,0)}
function preview(key){if(!presets[key])key="student";who=key;custom=null;auth="";page=menus[key].find(allowedPage)||"权限提示";tab="";filters={};render();window.scrollTo(0,0)}
function modal(title,body,onOk,ok="确认"){const d=$("#dialog"),f=$("#sheet");f.innerHTML='<h2>'+h(title)+'</h2>'+body+'<div class="actions"><button class="btn">'+h(ok)+'</button>'+btn("关闭","close","","secondary")+'</div>';f.onsubmit=e=>{e.preventDefault();const data=new FormData(f);const err=onOk(data);if(err){say(err);return}d.close()};if(!d.open)d.showModal()}
const idxBy=(arr,key)=>arr.find(x=>x.id===Number(key));
function authView(){
 const reg=auth==="register", opts=Object.entries(presets).filter(([k,v])=>v[3]===authChannel);
 return '<section class="auth"><div class="brand"><i class="mark"></i> 小蜂助学</div><h1>'+ (reg?"申请校园账号":(authChannel==="H5"?"校园服务登录":"管理后台登录"))+'</h1><p class="hint">请使用虚构资料。演示账号统一使用口令 1127。</p>'+ (reg?
 '<div class="chips">'+(authChannel==="PC"?["用工方"]:["学生","用工方"]).map(t=>btn(t,"regType",t,"chip "+(registerType===t?"active":""))).join("")+'</div><form id="regForm">'+field("登录名","user")+field(registerType==="学生"?"姓名":"单位名称","name")+(registerType==="学生"?field("学号（演示资料）","proof")+select("学院","college",dictOptions("学院")):select("单位类型","kind",[["商户","校内商户"],["部门","学校用工部门"]])+field("校内经营地点或部门地址","proof")+field("负责人联系方式（演示）","contact","text","","maxlength=60"))+'<button class="btn">提交认证申请</button></form>'+btn("返回登录","auth","login","secondary"):
 '<form id="signForm">'+field("登录账号","account","text",opts[0][1][2],'required list="demoNames" autocomplete="off"')+'<datalist id="demoNames">'+opts.map(([,v])=>'<option value="'+h(v[2])+'">'+h(v[1])+'</option>').join("")+db.regs.filter(r=>authChannel==="H5"||r.kind==="用工方").map(r=>'<option value="'+h(r.user)+'"></option>').join("")+'</datalist>'+field("演示口令","pin","password","1127",'required autocomplete="off"')+'<button class="btn">登录</button></form><div class="actions">'+btn("注册账号","auth","register","secondary")+btn(authChannel==="H5"?"电脑后台登录":"手机端登录","channel","","secondary")+'</div>')+'</section>'
}
function render(){
 $("#preview").value=who;
 if(auth){$("#stage").innerHTML=authView();return}
 if(custom&&custom.status!=="已通过"){$("#stage").innerHTML='<section class="auth"><h1>资格审核</h1>'+tag(custom.status,true)+para(custom.name+" · "+custom.kind)+para(custom.reason||"申请已提交至资助管理中心。")+(custom.status==="已退回"?btn("补充资料并重提","resubmit"):"")+'</section>';return}
 const nav=menus[who].filter(allowedPage),name=person(), title=presets[who][1];
 const body=page==="权限提示"||!allowedPage(page)?heading("当前账号没有该页面权限"):isStudent()?studentView():employerRoles.includes(who)?employerView():who==="center"?centerView():adminView();
 const navHTML=nav.map(p=>btn(p,"page",p,p===page?"selected":"")).join("");
 const brand='<div class="brand"><i class="mark"></i>小蜂助学</div>';
 if(mobile()){
 let guides=isStudent()?[["查看可报岗位","岗位"],["检查我的报名和排班","我的班次"],["核对工时与结算","我的"]]:[["筛选报名与邀请补位","报名与候补"],["现场查看到岗人员","现场考勤"],["处理请假与工时","事务"]];
 $("#stage").innerHTML='<div class="board"><aside class="guide"><div class="eyebrow">校园勤工助学 / 手机 H5</div><h1>'+ (isStudent()?"学生服务台":"用工工作台")+'</h1><p>'+ (isStudent()?"从找一个合适的班次，到核对每一笔工时酬金。":"查看现场排班、处理请假，并为临时空缺邀请候补。")+'</p><div class="walk"><small>页面导航</small>'+guides.map(([l,p])=>btn(l,"page",p,"jump")).join("")+'</div><p class="hint">顶部“预览”可切换演示账号，各角色共用本次操作数据。</p></aside><section class="phone"><header class="mobilehead">'+brand+'<small>'+h(name)+' <b class="avatar">'+h(name.slice(-1))+'</b></small></header><div class="mobilebody">'+body+'</div><nav class="bottom">'+navHTML+'</nav></section></div>';
 }else{$("#stage").innerHTML='<div class="desk"><aside class="sidebar">'+brand+'<nav class="nav">'+navHTML+'</nav></aside><section class="workspace"><header class="deskhead"><b>'+h(title)+' / '+h(page)+'</b><small>'+h(name)+' <span class="avatar">'+h(name.slice(-1))+'</span></small></header>'+body+'</section></div>'}
}
function title(t){return '<h1 class="title">'+h(t)+'</h1>'}
function navCards(items){return items.map(([l,p])=>btn(l,"page",p,"jump")).join("")}
function alerts(){return db.notices.filter(n=>n.who===person()).map((n,i)=>card(n.text,n.at?para(n.at.replace("T"," ")):"",n.page?btn("查看详情","notice",i,"secondary"):"")).join("")||empty("当前没有新消息。")}
function registrations(){return db.regs.filter(r=>(!filters.kind||filters.kind===r.kind)&&(!filters.queue||r.status==="待审核")).map(r=>card(r.name,para(r.kind+" · "+r.proof)+para([r.college,r.unitType,r.contact].filter(Boolean).join(" · "))+tag(r.status)+(r.history||[]).map(x=>para(x.join(" · "))).join(""),r.status==="待审核"?btn("通过","regApprove",r.id)+btn("退回","regReject",r.id,"secondary"):"")).join("")||empty("当前没有符合条件的资格申请。")}
