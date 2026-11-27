"use strict";

const requiredNumber = (min, max, step=1) => 'required min="'+min+'" max="'+max+'" step="'+step+'"';
let lastID = 0;
const uniqueID = () => lastID = Math.max(Date.now() * 1000, lastID + 1);
const display = (text, body) => modal(text, body, () => {}, "知道了");
const reasonField = label => textarea(label || "原因", "reason");
const values = data => Object.fromEntries(data);
const accountPin = name => Object.hasOwn(db.pins,name) ? db.pins[name] : "1127";
const draw = message => {render(); if (message) say(message);};

function download(name, body, type) {
  const anchor = document.createElement("a");
  anchor.href = URL.createObjectURL(new Blob([body], {type}));
  anchor.download = name;
  anchor.click();
  setTimeout(() => URL.revokeObjectURL(anchor.href), 2000);
}

function csv(name, rows) {
  const safeCell = cell => {
    const text = String(cell ?? "");
    const guarded = typeof cell === "string" && /^[\s]*[=+@-]/.test(text) ? "'" + text : text;
    return '"' + guarded.replaceAll('"','""') + '"';
  };
  download(name,"\ufeff"+rows.map(row => row.map(safeCell).join(",")).join("\r\n"),"text/csv;charset=utf-8");
}

function login(data) {
  const loginName = data.get("account").trim();
  const match = Object.entries(presets).find(([, value]) => value[3] === authChannel && value[2] === loginName);
  const applicant = db.regs.find(entry => entry.user === loginName && (authChannel === "H5" || entry.kind === "用工方"));
  const name = match?.[1][2] || applicant?.name;
  if (!name || accountPin(name) !== data.get("pin")) return say("账号或演示口令有误");
  if (db.disabled.includes(name)) return say("此账号已停用");
  if (match) return preview(match[0]);
  const key = applicant.kind === "学生" ? "student" : authChannel === "H5" ? "field" : "employer";
  preview(key);
  custom = applicant;
  render();
}

function register(data) {
  const {user,name,proof,kind,college,contact} = values(data);
  if (db.regs.some(entry => entry.user === user.trim()) || accountNames().includes(name.trim()) || accountNames().includes(user.trim()))
    return say("请使用不同的演示登录名和名称");
  if (registerType === "学生" && (["S26001","S26002"].includes(proof.trim()) || db.regs.some(entry => entry.kind==="学生" && entry.proof===proof.trim())))
    return say("该学号已经提交认证");
  db.regs.push({
    id:uniqueID(),kind:registerType,user:user.trim(),name:name.trim(),proof:proof.trim(),unitType:kind,
    college,contact,status:"待审核",history:[[db.clock,"提交申请"]]
  });
  auth = "login";
  save("已提交，可用新账号登录查看进度");
}

function reviewRegistration(entry, status, reason = "") {
  entry.status = status;
  entry.reason = reason;
  (entry.history ||= []).push([db.clock,status,reason].filter(Boolean));
  record(entry.name, "认证或入驻" + status);
  save("资格审核" + status);
}

function updateApplication(app, status, message) {
  app.status = status;
  record(app.who,message,"我的班次",String(akey(app)));
  save(message);
}

function submitApplications(data) {
  const chosen = [...data.getAll("shift").map(id=>[id,false]), ...data.getAll("wait").map(id=>[id,true])];
  if (!chosen.length) return say("请至少选择一个班次");
  const apps = mine();
  const valid = chosen.every(([id,waiting]) => {
    const shift = sh(id);
    return shift && canApply(shift) && (waiting || occupied(shift)<shift.quota) &&
      !apps.some(app=>app.sid===shift.id && [...working,...openApplication].includes(app.status));
  });
  if (!valid) return say("所选班次已截止、名额有变或已报名。请刷新班次后重新选择");
  for (const [id,waiting] of chosen) {
    const shift = sh(id);
    db.apps.push({who:person(),sid:shift.id,status:waiting?"候补中":"待筛选",note:data.get("note").trim()});
    record(ownerOf(job(shift.job)),person()+"提交了"+info(shift)+"的"+(waiting?"候补":"报名"),"报名与候补");
  }
  page = "我的班次";
  tab = "报名中";
  filters = {};
  save("已提交 " + chosen.length + " 个班次");
}

function hire(app, from) {
  if (app.status !== from) return say("报名状态已变更");
  const shift = sh(app.sid);
  if (shift.cancel || expired(slotStart(shift))) return say("该班次已开班或取消");
  if (occupied(shift) >= shift.quota) return say("该班次名额已满");
  if (conflicts(app.who,shift)) return say("已有录用班次与本班时间冲突");
  app.terms = employmentTerms(job(shift.job));
  updateApplication(app,"已录用",app.who+" 已录用 "+info(shift));
}

async function withEnrollmentLock(task) {
  if (!navigator.locks || !window.isSecureContext) return task();
  await navigator.locks.request(storageKey+"-enrollment", () => {
    try {
      const fresh = JSON.parse(localStorage.getItem(storageKey));
      if (fresh?.jobs) {
        db = migrate(fresh);
        if (custom) custom = registration(custom.name);
      }
    } catch {}
    task();
  });
}

function inviteMove(app) {
  const source = sh(app.sid), key = akey(app);
  if (db.moves.some(move=>move.i===key && move.status==="待答复")) return say("该班次已有调班请求");
  const candidates = unitShifts().filter(target => target.id!==source.id && !target.cancel &&
    !expired(slotStart(target)) && job(target.job).status==="已发布" && occupied(target)<target.quota);
  if (!candidates.length) return say("暂无可调入的班次");
  modal("发起调班", select("目标班次","to",candidates.map(target=>[target.id,job(target.job).title+" · "+info(target)])), data=>{
    db.moves.push({id:uniqueID(),i:key,to:Number(data.get("to")),status:"待答复"});
    record(app.who,"收到调班请求","我的班次",String(key));
    save("已发起调班，等待学生确认");
  });
}

function respondMove(id, accept) {
  const move = idxBy(db.moves,id), source = db.apps[move.i], target = sh(move.to);
  if (move.status !== "待答复") return say("该请求已处理");
  if (accept) {
    const existing = db.apps.find(entry=>entry.sid===target.id && entry.who===source.who && openApplication.includes(entry.status));
    if (source.status!=="已录用" || target.cancel || expired(slotStart(sh(source.sid))) || expired(slotStart(target)) ||
        occupied(target)>=target.quota || conflicts(source.who,target,source.sid) ||
        db.apps.some(entry=>entry.sid===target.id&&entry.who===source.who&&working.includes(entry.status))) return say("班次状态、名额或时间有变，原排班保留");
    source.status = "已调班";
    const destination = existing || {who:source.who,sid:target.id};
    destination.status = "已录用";
    destination.terms = target.job===sh(source.sid).job ? source.terms : employmentTerms(job(target.job));
    if (!existing) db.apps.push(destination);
  }
  move.status = accept ? "已同意" : "已拒绝";
  record(ownerOf(job(sh(source.sid).job)),source.who+move.status+"调班","请假与调班");
  save(accept ? "调班已生效" : "已保留原班次");
}

function vacancyForm(vacancy) {
  const saved = vacancy?.change?.terms || vacancy || {};
  const released = vacancy && ["已发布","已下架"].includes(vacancy.status);
  const categories = dictOptions("岗位类别");
  if (saved.category && !categories.some(([value])=>value===saved.category)) categories.push([saved.category,saved.category]);
  const content = field("岗位名称","title","text",saved.title)+field("工作地点","place","text",saved.place)+
    select("岗位类别","category",categories.length?categories:[["其他","其他"]],saved.category)+
    textarea("工作内容及招聘条件","desc",saved.desc)+field("报名截止时间","deadline","datetime-local",saved.deadline||addDays(db.clock,2))+
    field("时薪（元）","rate","number",saved.rate??db.rates[0],requiredNumber(0.01,10000,0.01))+
    field("每班补贴（元）","sub","number",saved.sub??0,requiredNumber(0,10000,0.01))+
    select("补贴领取条件","subRule",options(["整班","有核定工时","至少指定分钟"]),saved.subRule||"整班")+
    field("最低核定分钟数（用于指定分钟条件）","subMinimum","number",saved.subMinimum??60,requiredNumber(1,1440));
  modal(released?"提交关键条件变更":vacancy?"编辑岗位":"新建岗位",content,data=>{
    const terms = values(data);
    if (expired(terms.deadline)) return "请填写尚未截止的时间";
    for (const key of ["rate","sub","subMinimum"]) terms[key] = Number(terms[key]);
    if (!Object.hasOwn(db.places,terms.place)) Object.defineProperty(db.places,terms.place,{value:Object.keys(db.places).length+1,enumerable:true,configurable:true});
    if (released) vacancy.change = {terms,status:"待审批"};
    else if (vacancy) Object.assign(vacancy,terms,{reason:""});
    else db.jobs.push({...terms,id:uniqueID(),owner:ownUnit(),status:"草稿",version:1});
    save(released ? "变更已送审，现有录用条件保留" : "岗位已保存");
  },released?"提交审批":"保存草稿");
}

function approveVacancy(vacancy) {
  const form = select("困难生同等条件优先","priority",[["no","关闭"],["yes","启用"]],vacancy.priority?"yes":"no");
  modal("审核发布岗位",form,data=>{
    const change = vacancy.change;
    if (change?.status==="待审批") {
      for (const entry of db.apps.filter(item=>sh(item.sid).job===vacancy.id&&working.includes(item.status)))
        entry.terms ||= employmentTerms(vacancy);
      Object.assign(vacancy,change.terms,{version:vacancy.version+1});
      delete vacancy.change;
    } else vacancy.status = "已发布";
    vacancy.priority = data.get("priority")==="yes";
    vacancy.reason = "";
    record(ownerOf(vacancy),"岗位审批已通过","岗位管理");
    save("岗位审批已通过");
  },"批准");
}

function addShifts() {
  const vacancies = unitJobs().filter(entry=>entry.status==="已发布");
  if (!vacancies.length) return say("请先发布岗位");
  modal("批量新增班次",select("岗位","job",vacancies.map(entry=>[entry.id,entry.title]))+
    textarea("用工日期（每行一个，格式 YYYY-MM-DD）","dates",addDays(today(),1))+
    timeInput("开始","start","11:30")+timeInput("结束","end","13:00")+
    field("本批报名截止（选填）","closeAt","datetime-local","","")+
    field("每班名额","quota","number","2",requiredNumber(1,1000)),data=>{
      const form = values(data);
      const dates = [...new Set(form.dates.trim().split(/[\s,，]+/))];
      if (!dates.every(date=>/^\d{4}-\d{2}-\d{2}$/.test(date) && !isNaN(Date.parse(date)) && new Date(date+"T00:00Z").toISOString().slice(0,10)===date)) return "请填写有效日期";
      if (form.end<=form.start || dates.some(date=>expired(date+"T"+form.start))) return "班次必须尚未开班，结束也须晚于开始";
      if (form.closeAt && (expired(form.closeAt) || dates.some(date=>form.closeAt>date+"T"+form.start))) return "报名截止需晚于当前时间，并且不晚于首个班次开班";
      const jobID = Number(form.job);
      if (db.shifts.some(shift=>!shift.cancel && shift.job===jobID && dates.includes(shift.date) && shift.start===form.start && shift.end===form.end)) return "已存在相同日期和时段的班次";
      for (const date of dates) {
        const closeAt = form.closeAt || (expired(job(jobID).deadline) ? date+"T"+form.start : "");
        db.shifts.push({id:uniqueID(),job:jobID,date,start:form.start,end:form.end,closeAt,
          label:"周"+"日一二三四五六"[new Date(date+"T00:00Z").getUTCDay()],quota:Number(form.quota)});
      }
      save("已批量新增 "+dates.length+" 个班次");
    });
}

function cancelShift(shift) {
  modal("取消班次",para(info(shift))+reasonField("取消原因"),data=>{
    if (expired(slotStart(shift))) return "这个班次已经开始";
    shift.cancel = true;
    for (const app of db.apps.filter(entry=>entry.sid===shift.id && [...working,...openApplication].includes(entry.status))) {
      app.status = "已取消";
      app.reason = data.get("reason");
      record(app.who,"班次取消 · "+app.reason,"我的班次",String(akey(app)));
    }
    for (const move of db.moves.filter(entry=>entry.status==="待答复"&&(db.apps[entry.i].sid===shift.id||entry.to===shift.id))) move.status="已取消";
    save("班次已取消，排班冲突已解除");
  });
}

function storeAttendance(app, start, end, pending, reason = "") {
  const shift = sh(app.sid), key = String(akey(app));
  const count = end && start ? Math.max(0,Math.min(minute(end),minute(shift.end))-Math.max(minute(start),minute(shift.start))) : 0;
  db.attendance[key] = {start,end};
  app.status = end ? "已签退" : "已签到";
  if (end) {
    db.hours[key] = {sid:app.sid,name:app.who,actual:count,minutes:count,status:pending?"补卡待核":"待学生确认",reason};
    record(pending?ownerOf(job(shift.job)):app.who,pending?"收到补卡申请":"待核对班次工时",pending?"工时审核":"考勤与工时",key);
  }
  save(end ? pending?"已提交补卡核实":"已签退，工时待确认" : start>shift.start?"已签到，标记迟到":"已签到");
}

function punch(app) {
  const shift = sh(app.sid), place = app.terms?.place || job(shift.job).place, {marks} = assessment(app);
  const first = !marks.start;
  const suggested = db.clock.slice(11,16);
  modal(first?"模拟扫码签到":"模拟扫码签退",para(place+" · "+info(shift))+
    field("扫描或输入地点码","code","text",placeCode(place))+
    timeInput(first?"到岗时间":"离岗时间","at",suggested)+
    btn("识别二维码图片","scanImage","","secondary"),data=>{
      const at = data.get("at"), code = data.get("code").trim();
      if (code !== placeCode(place) || shift.date!==today() || shift.cancel ||
          !working.includes(app.status) || (first && (at>=shift.end || minute(shift.start)-minute(at)>30)))
        return "地点、时间或已录用排班不匹配";
      if (!first && at<=marks.start) return "离岗时间须晚于到岗时间";
      if (db.hours[akey(app)]) return "该班次已经生成工时";
      storeAttendance(app,marks.start||at,first?"":at,false);
    },"确认模拟打卡");
}

function scanImage() {
  if (!("BarcodeDetector" in window)) return say("当前浏览器可手动输入二维码下方的地点码");
  const upload = document.createElement("input");
  upload.type = "file";
  upload.accept = "image/*";
  upload.setAttribute("capture","environment");
  upload.onchange = async () => {
    if (!upload.files.length) return;
    try {
      const bitmap = await createImageBitmap(upload.files[0]);
      const results = await new BarcodeDetector({formats:["qr_code"]}).detect(bitmap);
      bitmap.close();
      if (results.length && $("#sheet [name=code]")) $("#sheet [name=code]").value = results[0].rawValue;
      else say("未识别到地点码，可手动输入");
    } catch { say("未识别到地点码，可手动输入"); }
  };
  upload.click();
}

function makeup(app) {
  const shift = sh(app.sid), {marks} = assessment(app);
  modal("补报缺卡",para(info(shift))+
    (marks.start?para("原签到 "+marks.start):timeInput("实际到岗","start",shift.start))+
    (marks.end?para("原签退 "+marks.end):timeInput("实际离岗","end",shift.end))+reasonField("补卡原因"), data=>{
      const start = marks.start || data.get("start"), end = marks.end || data.get("end");
      if (start>=end) return "离岗时间须晚于到岗时间";
      if (db.hours[akey(app)]) return "该班次已有工时记录";
      storeAttendance(app,start,end,true,data.get("reason"));
    },"提交补卡");
}

function extraHours(key) {
  const row = db.hours[key], shift = sh(row.sid);
  modal("申报额外工时",timeInput("开始时间","start",shift.end)+timeInput("结束时间","end","")+reasonField("工作事由"),data=>{
    const {start,end,reason} = values(data);
    if (end<=start || (start<shift.end&&end>shift.start)) return "请填写班次以外的有效时段";
    const attendance = db.attendance[key];
    if (attendance?.start && (start<attendance.start || end>attendance.end)) return "额外工时须在到岗与离岗记录之内";
    const extra = minute(end)-minute(start);
    row.actual += extra;
    row.minutes += extra;
    row.reason = "额外 "+start+"–"+end+" · "+reason;
    row.status = "待单位审核";
    record(ownerOf(job(shift.job)),row.name+"提交额外工时","工时审核",key);
    save("额外工时已提交");
  });
}

function lateHours(key) {
  const original = db.hours[key], shift = sh(original.sid);
  modal("申报遗漏工时补结",para(info(shift)+" · 原已核定 "+original.minutes+" 分钟")+
    field("需补计的分钟数","minutes","number","",requiredNumber(1,1440))+reasonField("遗漏时段和核实依据"),data=>{
      const minutes = Number(data.get("minutes"));
      const previous = Object.values(db.hours).filter(row=>row.source===key);
      if (previous.some(row=>row.status!=="已锁定")) return "该班次已有一条补结申请在办理";
      if (original.actual+previous.reduce((sum,row)=>sum+row.actual,0)+minutes>1440) return "单班工时不能超过一天";
      const amendment = "supplement-" + uniqueID();
      db.hours[amendment]={sid:shift.id,name:original.name,source:key,minutes,actual:minutes,
        status:"待单位审核",reason:data.get("reason")};
      record(ownerOf(job(shift.job)),original.name+"申报遗漏工时","工时审核",amendment);
      save("遗漏工时已提交用工方核实");
    });
}

function unitHour(key) {
  const row = db.hours[key];
  modal("核实工时",field("核实分钟数","minutes","number",row.minutes,requiredNumber(0,1440))+
    textarea("核实意见（选填）","opinion",row.opinion,""),data=>{
      row.minutes = Number(data.get("minutes"));
      row.opinion = data.get("opinion");
      row.status = ["补卡待核","异议中"].includes(row.status)?"待学生确认":"待中心复核";
      record(row.name,row.status==="待学生确认"?"考勤已核实，请确认工时":"用工方已审核工时","考勤与工时",key);
      save("工时已核实");
    });
}

function lockRows(keys, override) {
  for (const key of keys) {
    const row = db.hours[key];
    if (override) {
      row.minutes = Number(override.get("minutes"));
      row.review = override.get("review");
    } else row.review = "批量核对考勤";
    row.lockedAt = db.clock;
    row.status = "已锁定";
    record(row.name,"中心已复核工时","考勤与工时",key);
  }
  save("已锁定 "+keys.length+" 条工时");
}

function publishBills(month,supplemental) {
  const names = billCandidates(month,supplemental);
  if (!names.length) return say("当前没有可出单的学生。请核完当月考勤和工时");
  modal(supplemental?"公示补结明细":"生成并公示个人月单",
    para("结算月份 "+month)+select("已完成复核的学生","name",options(names))+
    field("公示开始时间","published","datetime-local",db.clock)+field("公示天数","days","number",db.days,requiredNumber(1,31)), data=>{
      const {name,published,days} = values(data), id = keyForBill(name,month);
      if (published<db.clock) return "公示开始时间须为当前或将来";
      const previous = db.bills[id], pending = postings(name,month,previous);
      const items = calculateItems(pending);
      if (previous) {
        const priorRows = monthlyRows(name,month).filter(([key])=>(previous.entries||[]).includes(key));
        const grandTotals = calculateItems([...priorRows,...pending]);
        for (const item of items) {
          const full = grandTotals.find(entry=>entry.id===item.id);
          const already = previous.items.filter(entry=>entry.group===item.id || entry.id===item.id).reduce((sum,entry)=>sum+entry.cents,0);
          if (full && already) item.cents = full.cents-already;
          item.group = item.id;
          item.id += "|"+uniqueID();
          item.title += "（补结）";
        }
      }
      const priorItems = (previous?.items||[]).map(item=>({...item,closed:true}));
      const current = {id,name,month,items:[...priorItems,...items],entries:[...(previous?.entries||[]),...pending.map(([key])=>key)],
        published,deadline:addDays(published,Number(days)),status:"公示中"};
      if (previous) current.history = [...(previous.history||[]),{published:previous.published,deadline:previous.deadline,status:previous.status}];
      db.bills[id] = current;
      filters.month = month;
      record(name,supplemental?"补结明细已公示":"个人结算单已公示","我的结算",id);
      save(supplemental?"已公示补结明细":"个人月结单已公示");
    });
}

function appealItem(args) {
  const [key,itemID] = JSON.parse(args), bill = db.bills[key];
  const item = bill.items.find(entry=>String(entry.id)===String(itemID));
  if (bill.name!==person() || item.closed || expired(bill.deadline) || db.clock<bill.published || bill.status==="已定稿") return say("该明细当前无法申诉");
  modal("对岗位明细申诉",para(item.title+" · "+item.owner)+reasonField("申诉理由"),data=>{
    if (db.appeals.some(entry=>entry.bill===key&&String(entry.item)===String(itemID)&&entry.status!=="已裁定")) return "该明细已有正在处理的申诉";
    db.appeals.push({id:uniqueID(),bill:key,item:itemID,owner:item.owner,title:item.title,name:person(),status:"待单位核实",reason:data.get("reason")});
    record(item.owner,"收到"+bill.month+"岗位明细申诉","本单位结算");
    save("申诉已送交争议岗位所属单位");
  });
}

function resolveAppeal(entry) {
  const bill = db.bills[entry.bill], item = bill.items.find(row=>String(row.id)===String(entry.item));
  modal("裁定结算申诉",para(item.title+" · 原小计 "+showMoney(item.cents))+para("单位意见　"+entry.opinion)+
    appealEvidence(bill,item)+
    field("调整金额（元，可填 0）","delta","number","0",requiredNumber(-100000,100000,0.01))+reasonField("裁定理由"),data=>{
      const cents = Math.round(Number(data.get("delta"))*100), reason = data.get("reason");
      if (item.cents+adjustmentTotal(bill,item)+cents<0) return "调整后的金额不能为负数";
      db.adjustments.push({bill:bill.id,item:item.id,appeal:entry.id,cents,reason,by:person(),at:db.clock});
      entry.result = reason+" · 调整 "+showMoney(cents);
      entry.status = "已裁定";
      record(entry.name,"岗位明细申诉已裁定","我的结算",bill.id);
      save("裁定已记入独立调整记录");
    });
}

function appealEvidence(bill,item) {
  const entries = monthlyRows(bill.name,bill.month).filter(([key,row])=>{
    if (!bill.entries?.includes(key)) return false;
    const terms = db.apps[Number(row.source || key)]?.terms || employmentTerms(job(sh(row.sid).job));
    return terms.owner===item.owner && (item.job ? terms.job===item.job && terms.rate===item.rate : terms.title===item.title);
  });
  return entries.length ? details("查看该岗位的考勤与核定记录", entries.map(([key,row])=>{
    const app = db.apps[Number(row.source || key)];
    return para(info(sh(row.sid))+" · 申报 "+row.actual+" 分钟 · 核定 "+row.minutes+" 分钟")+
      (app ? attendanceDetails(app) : "")+(row.review ? para(row.review) : "");
  }).join("")) : "";
}

function submitFeedback(question) {
  modal("问答反馈",select("本条回答","helpful",[["yes","有帮助"],["no","待改进"]])+textarea("补充说明（选填）","note","",""),data=>{
    db.feedback.push({question,helpful:data.get("helpful")==="yes",note:data.get("note"),at:db.clock});
    save("反馈已收到");
  });
}

function answer(question) {
  const personal = /(?:我|本人).*(?:工时|小时)/.test(question);
  if (personal) {
    const queried = question.match(/\d{4}-\d{2}/)?.[0] || thisMonth();
    return display("本人工时查询",para(queried+" 已确认 "+confirmedMinutes(person(),queried)+" 分钟。")+btn("反馈","feedback",question,"secondary"));
  }
  const match = pickedClause(question);
  const reply = match ? para(match.clause.text)+tag(match.doc.title+" · "+match.clause.number)+para("版本 "+match.doc.version+" · 生效 "+match.doc.effective) :
    para("未查到相关条款。可查阅制度原文，或向资助管理中心咨询。");
  display("制度问答",reply+btn("反馈","feedback",question,"secondary"));
}

function editDoc(index) {
  const entry = db.docs[index] || {title:"",version:"1.0",effective:today(),clauses:[]};
  const original = entry.clauses.map(row=>[row.number,row.keywords,row.text].join(" | ")).join("\n");
  modal("维护制度原文",field("制度名称","title","text",entry.title)+field("版本","version","text",entry.version)+
    dayInput("生效日期","effective",entry.effective)+
    textarea("原文条款（逐行填写，条款号 | 检索词 | 原文）","clauses",original),data=>{
      const draft = values(data);
      draft.clauses = draft.clauses.trim().split(/\n/).map(line=>{
        const [number,keywords,...text] = line.split("|");
        return {number:number?.trim(),keywords:keywords?.trim(),text:text.join("|").trim()};
      });
      if (!draft.clauses.every(row=>row.number&&row.keywords&&row.text)) return "每条须填写条款号、检索词和原文";
      if (db.docs.some((row,i)=>i!==index&&row.title===draft.title&&row.version===draft.version)) return "此制度版本已存在";
      if (index<0) db.docs.push(draft);
      else db.docs[index] = draft;
      save("制度版本已保存");
    });
}

function permissions(role) {
  const hidden = db.permissions[role]?.hidden || [];
  const unique = [...new Set(Object.entries(presets).filter(([,v])=>v[1]===role).flatMap(([key])=>menus[key]))];
  const subsidiaries = ({
    学生:["岗位详情","考勤与工时","我的结算","消息","制度与问答","个人资料"],
    用工方:["单位消息","班次名单"],
    资助管理中心:[],系统管理员:[]
  })[role];
  const allowed = [...unique,...subsidiaries].filter(menu=>!(role==="系统管理员"&&menu==="角色与权限"));
  const fields = allowed.map(menu=>check("hide",menu,"隐藏「"+menu+"」").replace("type=\"checkbox\"",hidden.includes(menu)?'type="checkbox" checked':'type="checkbox"')).join("");
  modal("配置 "+role+" 权限",select("业务操作范围","scope",[["write","本角色可读写"],["read","本角色只读"]],db.permissions[role]?.readOnly?"read":"write")+fields,data=>{
    db.permissions[role] = {hidden:data.getAll("hide"),readOnly:data.get("scope")==="read"};
    save("角色权限已保存");
  });
}

function dictionary(index) {
  const entry = db.dict[index] || {type:"岗位类别",name:""};
  modal("维护字典项",select("类别","type",options(["岗位类别","单位类型","学院"]),entry.type)+field("名称","name","text",entry.name),data=>{
    const row = values(data);
    if (db.dict.some((item,i)=>i!==index && item.type===row.type && item.name===row.name)) return "此类别已有同名选项";
    if (index<0) db.dict.push(row);
    else db.dict[index] = {...entry,...row};
    save("字典项已保存");
  });
}

function restore() {
  const form = '<label class="field">选择原型备份<input type="file" name="backup" accept=".json,application/json" required></label>';
  modal("恢复本机演示数据",para("当前浏览器的演示数据将由所选备份替换。")+form,data=>{
    data.get("backup").text().then(source=>{
      try {
        const incoming = JSON.parse(source);
        if (!incoming || !["jobs","shifts","apps","regs","docs","dict","notices","logs","appeals","moves"].every(key=>Array.isArray(incoming[key])) ||
            !["hours","attendance","bills"].every(key=>incoming[key] && typeof incoming[key]==="object" && !Array.isArray(incoming[key])) ||
            !incoming.shifts.every(shift=>incoming.jobs.some(vacancy=>vacancy.id===shift.job)) ||
            !incoming.apps.every(app=>incoming.shifts.some(shift=>shift.id===app.sid))) throw Error("备份格式不正确");
        db = migrate(incoming);
        save("已恢复演示备份");
      } catch { say("备份格式无法读取"); }
    }).catch(()=>say("备份文件读取失败"));
  },"恢复数据");
}

function navigateNotice(index) {
  const entry = db.notices.filter(n=>n.who===person())[index];
  if (!entry || !allowedPage(entry.page)) return say("无法打开这条消息");
  page = entry.page;
  tab = "";
  filters = {};
  if (entry.page==="我的班次" && db.apps[Number(entry.arg)]?.who===person()) {
    const app = db.apps[Number(entry.arg)];
    tab = openApplication.includes(app.status)?"报名中":["已录用","已签到","请假待审"].includes(app.status)?"已录用":"已结束";
    filters.app = entry.arg;
  }
  if (entry.page==="我的结算") filters.bill = entry.arg;
  if (entry.page==="考勤与工时" || entry.page==="工时审核") {
    filters.hour = entry.arg;
    if (db.hours[entry.arg]) filters.month = monthOf(sh(db.hours[entry.arg].sid));
  }
  draw();
}

const navigation = new Set(["close","page","tab","clearFilters","notice","hourNotice","roster","job","auth","regType","channel","scanImage","showQR","printQR","ask","report","exportBill","queue","backup","permissions"]);
function isReadOnly() {
  return Boolean(db.permissions[roleKey()]?.readOnly);
}

function handle(action,arg) {
  const key = Number(arg), app = db.apps[key], vacancy = job(key), applicant = idxBy(db.regs,key);
  if (!auth && isReadOnly() && !navigation.has(action)) return say("当前角色仅能查看");
  switch (action) {
    case "close": $("#dialog").close(); break;
    case "page": showPage(arg); break;
    case "tab": tab=arg; filters.app=""; draw(); break;
    case "clearFilters": filters={}; draw(); break;
    case "notice": navigateNotice(key); break;
    case "hourNotice":
      if (allowedPage("考勤与工时")) { page="考勤与工时";filters={hour:arg};draw(); }
      break;
    case "roster":
      if (allowedPage("班次名单")) {page="班次名单";tab=arg;filters={};draw();}
      break;
    case "job":
      if (!allowedPage("岗位") || !allowedPage("岗位详情")) break;
      focusJob=key;page="岗位详情";draw();window.scrollTo(0,0);break;
    case "auth": auth=arg;if (auth==="register"&&authChannel==="PC") registerType="用工方";draw();break;
    case "regType": registerType=arg;draw();break;
    case "channel": authChannel=authChannel==="H5"?"PC":"H5";draw();break;
    case "regApprove": {
      if (applicant.kind==="学生") modal("核验学生身份",select("家庭经济困难认定","hardship",[["no","一般"],["yes","已认定"]]),data=>{
        applicant.hardship=data.get("hardship")==="yes";
        reviewRegistration(applicant,"已通过");
      },"确认通过");
      else reviewRegistration(applicant,"已通过");
      break;
    }
    case "regReject":
      modal("退回资格申请",reasonField("退回原因"),data=>reviewRegistration(applicant,"已退回",data.get("reason")));break;
    case "resubmit":
      modal("补充认证资料",field("更新认证资料","proof","text",custom.proof),data=>{
        const proof=data.get("proof").trim();
        if (custom.kind==="学生"&&(["S26001","S26002"].includes(proof)||db.regs.some(r=>r!==custom&&r.kind==="学生"&&r.proof===proof))) return "该学号已被使用";
        custom.proof=proof;reviewRegistration(custom,"待审核");
      });break;
    case "profile":
      modal("编辑个人资料",select("学院","college",dictOptions("学院"),studentInfo(person()).college)+field("联系方式（选填）","contact","text",profile(person()).contact,"maxlength=60"),data=>{
        db.profiles[person()]=values(data);save("个人资料已保存");
      });break;
    case "hire": case "accept":
      withEnrollmentLock(()=>{
        const current=db.apps[key];
        if (!current || (action==="hire"?ownerOf(job(sh(current.sid).job))!==ownUnit():current.who!==person())) return say("当前账号无法处理该班次");
        hire(current,action==="hire"?"待筛选":"待接受");
      });
      break;
    case "reject": updateApplication(app,"未录用","本班次未录用");break;
    case "waitlist": updateApplication(app,"候补中","该班次名额已满，已转为候补");break;
    case "invite":
      if (occupied(sh(app.sid))>=sh(app.sid).quota || expired(slotStart(sh(app.sid)))) return say("暂无可用名额");
      updateApplication(app,"待接受","收到 "+info(sh(app.sid))+" 的补位邀请");break;
    case "decline": updateApplication(app,"已婉拒","已婉拒补位");break;
    case "withdraw": updateApplication(app,"已撤回","已撤回本班报名");break;
    case "leave":
      modal("申请班次请假",para(info(sh(app.sid)))+reasonField("请假原因"),data=>{
        if (expired(slotStart(sh(app.sid)))) return "班次已开始";
        app.reason=data.get("reason");
        record(ownerOf(job(sh(app.sid).job)),app.who+"提交请假申请","请假与调班");
        updateApplication(app,"请假待审","请假已提交，原班次保留");
      });break;
    case "allow": updateApplication(app,"已请假","请假已批准，名额已释放");break;
    case "deny": updateApplication(app,"已录用","请假未获批准，保留原排班");break;
    case "move": inviteMove(app);break;
    case "moveYes": withEnrollmentLock(()=>respondMove(key,true));break;
    case "moveNo": respondMove(key,false);break;
    case "newJob": vacancyForm();break;
    case "editJob": vacancyForm(vacancy);break;
    case "submitJob": vacancy.status="待审批";save("岗位已提交审批");break;
    case "approveJob": approveVacancy(vacancy);break;
    case "rejectJob":
      modal("退回岗位",reasonField("退回原因"),data=>{
        const entry=vacancy.change?.status==="待审批"?vacancy.change:vacancy;
        entry.status="已退回";
        entry.reason=data.get("reason");
        record(ownerOf(vacancy),"岗位已退回 · "+entry.reason,"岗位管理");
        save("岗位已退回");
      });break;
    case "toggleJob": vacancy.status=vacancy.status==="已发布"?"已下架":"已发布";save("岗位"+vacancy.status);break;
    case "addShift": addShifts();break;
    case "cancelShift": cancelShift(sh(key));break;
    case "showQR":
      display("工作地点固定二维码",'<div class="print-qr">'+qrImage(placeCode(arg))+para(arg)+para(placeCode(arg))+'</div>'+btn("打印地点二维码","printQR"));break;
    case "printQR": window.print();break;
    case "punch": punch(app);break;
    case "scanImage": scanImage();break;
    case "makeup": makeup(app);break;
    case "absence": {
      const key=String(akey(app)), shift=sh(app.sid);
      modal("核实未到岗",para(info(shift))+reasonField("核实依据"),data=>{
        if (db.hours[key] || !assessment(app).flags.some(flag=>flag.startsWith("缺"))) return "当前考勤已处理";
        db.hours[key]={sid:app.sid,name:app.who,actual:0,minutes:0,status:"待学生确认",reason:"未到岗 · "+data.get("reason")};
        record(app.who,"用工方已记录未到岗，请核对","考勤与工时",key);
        save("未到岗已登记，请学生确认");
      });break;
    }
    case "hourOK":
      db.hours[arg].status="待单位审核";
      record(ownerOf(job(sh(db.hours[arg].sid).job)),person()+"确认了班次工时","工时审核",arg);
      save("工时已确认");break;
    case "extra": extraHours(arg);break;
    case "lateHours": lateHours(arg);break;
    case "issue":
      modal("工时异议",reasonField("异议内容"),data=>{
        const row=db.hours[arg];row.reason=data.get("reason");row.status="异议中";
        record(ownerOf(job(sh(row.sid).job)),person()+"提交工时异议","工时审核",arg);
        save("已提交工时异议");
      });break;
    case "unitHour": unitHour(arg);break;
    case "lock": {
      const row=db.hours[arg], excess=Math.max(0,monthlyTotal(row.name,monthOf(sh(row.sid)))-db.limit*60);
      modal("复核并锁定",para("原始申报 "+row.actual+" 分钟"+(excess?" · 月累计超额 "+excess+" 分钟":""))+
        field("核定分钟数","minutes","number",row.minutes,requiredNumber(0,1440))+
        textarea("复核意见","review",excess?"":"已核对考勤记录"),data=>lockRows([arg],data));break;
    }
    case "publish": publishBills(arg,false);break;
    case "supplement": publishBills(arg,true);break;
    case "appeal": appealItem(arg);break;
    case "unitAppeal": {
      const entry=idxBy(db.appeals,key);
      if (entry.owner!==ownUnit()) break;
      const bill=db.bills[entry.bill], item=bill.items.find(row=>String(row.id)===String(entry.item));
      modal("核实结算申诉",para(entry.reason)+appealEvidence(bill,item)+reasonField("核实意见"),data=>{
        entry.opinion=data.get("reason");entry.status="待中心裁定";save("核实意见已提交中心");
      });break;
    }
    case "resolve": resolveAppeal(idxBy(db.appeals,key));break;
    case "finalize": {
      const bill=db.bills[arg];
      if (!expired(bill.deadline)||db.appeals.some(entry=>entry.bill===arg&&entry.status!=="已裁定")) return say("公示或申诉尚未结束");
      bill.status="已定稿";
      record(bill.name,"个人结算单已定稿","我的结算",bill.id);
      save("结算已定稿");break;
    }
    case "exportBill": {
      const bill=db.bills[arg], rows=bill.items.filter(item=>item.owner===ownUnit());
      if (bill.status!=="已定稿"||!rows.length) return say("当前没有可导出的定稿明细");
      csv("本单位定稿清单-"+bill.month+".csv",[["学生","岗位","分钟","补贴","结算金额"],...rows.map(item=>[
        bill.name,item.title,item.minutes,item.sub/100,(item.cents+adjustmentTotal(bill,item))/100])]);
      save("导出 "+bill.month+" 本单位结算清单");break;
    }
    case "report": {
      const [kind,month]=JSON.parse(arg), [headers,rows]=reportData(kind,month);
      csv(kind+"-"+month+".csv",[headers,...rows]);
      save("导出 "+month+" "+kind);break;
    }
    case "queue": {
      const [target,kind]=JSON.parse(arg);
      if (!allowedPage(target)) return say("该页面未授权");
      page=target;tab="";filters={kind,queue:true};draw();break;
    }
    case "ask": answer("我本月已确认多少工时");break;
    case "feedback": submitFeedback(arg);break;
    case "doc": editDoc(-1);break;
    case "editDoc": editDoc(key);break;
    case "rules":
      modal("业务规则",field("月工时上限（小时）","limit","number",db.limit,requiredNumber(1,744))+
        field("默认公示天数","days","number",db.days,requiredNumber(1,31))+
        field("时薪档位（元，逗号分隔）","rates","text",db.rates.join("，")),data=>{
          const rates=data.get("rates").trim().split(/[,，\s]+/).map(Number);
          if (rates.some(rate=>!Number.isFinite(rate)||rate<=0||rate>10000||Number(rate.toFixed(2))!==rate)) return "请填写有效时薪，最多两位小数";
          db.limit=Number(data.get("limit"));db.days=Number(data.get("days"));db.rates=[...new Set(rates)].sort((a,b)=>a-b);save("业务规则已更新");
        });break;
    case "permissions": permissions(arg);break;
    case "dict": dictionary(-1);break;
    case "editDict": dictionary(key);break;
    case "toggleDict": db.dict[key].disabled=!db.dict[key].disabled;save("字典项状态已保存");break;
    case "toggleUser":
      db.disabled=db.disabled.includes(arg)?db.disabled.filter(name=>name!==arg):[...db.disabled,arg];
      save("账号状态已更新 · "+arg);break;
    case "resetPin":
      modal("重置演示口令",field("新口令（至少四个字符）","pin","password","",'required minlength="4" maxlength="40"'),data=>{
        db.pins[arg]=data.get("pin");save("已重置 "+arg+" 的口令");
      });break;
    case "toggleAI": db.ai=!db.ai;save("问答开关已更新");break;
    case "backup":
      save("导出本机演示备份");
      download("小蜂助学原型备份.json",JSON.stringify(db,null,2),"application/json");
      break;
    case "restore": restore();break;
  }
}

document.addEventListener("click",event=>{
  const button=event.target.closest("[data-action]");
  if (!button) return;
  handle(button.dataset.action,button.dataset.arg);
});

document.addEventListener("submit",event=>{
  const form=event.target;
  if (!["signForm","regForm","applyForm","filterForm","lockForm","questionForm"].includes(form.id)) return;
  event.preventDefault();
  const data=new FormData(form);
  if (form.id==="filterForm") {filters=values(data);draw();return;}
  if (form.id==="signForm") return login(data);
  if (isReadOnly() && form.id!=="questionForm" && form.id!=="regForm") return say("当前角色仅能查看");
  if (form.id==="regForm") return register(data);
  if (form.id==="applyForm") return submitApplications(data);
  if (form.id==="questionForm") return answer(data.get("question").trim());
  const keys=data.getAll("hours").filter(key=>db.hours[key]?.status==="待中心复核");
  if (!keys.length) return say("请至少选择一条工时");
  if (keys.some(key=>monthlyTotal(db.hours[key].name,monthOf(sh(db.hours[key].sid)))>db.limit*60)) return say("含超额工时，请逐条核定");
  lockRows(keys);
});

$("#preview").innerHTML=Object.entries(presets).map(([key,info])=>'<option value="'+key+'">'+h(info[0])+'</option>').join("");
$("#preview").onchange=event=>preview(event.target.value);
$("#loginLink").onclick=()=>{authChannel=mobile()?"H5":"PC";auth="login";draw();};
$("#clockLink").onclick=()=>modal("设置演示时间",field("演示日期和时间","clock","datetime-local",db.clock)+
  para("推进到班次结束可查看缺卡，推进到个人公示截止可定稿。"),data=>{
    const previous=db.clock;
    db.clock=data.get("clock");
    for (const app of db.apps) {
      const shift=sh(app.sid), flags=assessment(app).flags.filter(flag=>flag.startsWith("缺"));
      if (flags.length && previous<slotEnd(shift) && !app.anomalyNotified) {
        app.anomalyNotified=true;
        record(app.who,"考勤提醒 · "+flags.join("、"),"考勤与工时");
      }
    }
    save("演示时间已更新");
  });
$("#restart").onclick=()=>modal("重置原型演示数据",para("恢复示例岗位、班次和演示账号。"),()=>{
  db=migrate(seed());preview("student");save();
},"重置");
window.addEventListener("storage",event=>{
  if (event.key!==storageKey || !event.newValue || $("#dialog").open) return;
  try {
    const fresh=JSON.parse(event.newValue);
    if (!fresh?.jobs) return;
    db=migrate(fresh);
    if (custom) custom=registration(custom.name);
    draw();
  } catch {}
});
preview(location.hash.slice(1)||"student");
