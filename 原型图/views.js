"use strict";

const mine = () => db.apps.filter(app => app.who === person());
const unitShifts = () => db.shifts.filter(shift => ownerOf(job(shift.job)) === ownUnit());
const unitApps = () => db.apps.filter(app => unitShifts().some(shift => shift.id === app.sid));
const options = values => [...new Set(values)].sort().map(value => [value, value]);
const any = (values, label = "全部") => [["", label], ...options(values)];
const dictOptions = type => options(db.dict.filter(entry => entry.type === type && !entry.disabled).map(entry => entry.name));
const badgeList = values => values.map(value => tag(value, true)).join(" ");
const details = (label, body) => '<details><summary>' + h(label) + '</summary>' + body + '</details>';
const timeInput = (label, key, value, optional = false) => field(label, key, "time", value, optional ? "" : "required");
const dayInput = (label, key, value, optional = false) => field(label, key, "date", value, optional ? "" : "required");
const monthInput = (label, key, value) => field(label, key, "month", value, "required");
const viewClock = () => new Date(db.clock + ":00Z").toLocaleString("zh-CN", {timeZone:"UTC", month:"long", day:"numeric", weekday:"long", hour:"2-digit", minute:"2-digit"});

function attendanceDetails(app) {
  const {marks, flags} = assessment(app);
  return para("签到 " + (marks.start || "—") + "　签退 " + (marks.end || "—")) + badgeList(flags);
}

function shiftCard(app, staff = false) {
  const shift = sh(app.sid), vacancy = job(shift.job), key = akey(app);
  const {flags} = assessment(app);
  const conflict = conflicts(app.who, shift);
  const needsMakeup = flags.some(flag => flag.startsWith("缺")) && !db.hours[key];
  let actions = "";
  let infoHTML = para(info(shift) + " · " + (app.terms?.place || vacancy.place)) + tag(shift.cancel ? "已取消" : app.status, true);
  if (openApplication.includes(app.status) && conflict) infoHTML += tag("时间冲突");
  if (app.reason) infoHTML += para(app.reason);
  if (app.terms) infoHTML += para("录用时薪 " + app.terms.rate + " 元 / 小时");
  if (working.includes(app.status)) infoHTML += attendanceDetails(app);
  if (staff) {
    const student = studentInfo(app.who);
    infoHTML += para(student.college + " · " + student.number);
    if (app.note) infoHTML += para("报名说明　" + app.note);
    if (vacancy.priority && student.hardship) infoHTML += tag("同等条件优先");
    if (openApplication.includes(app.status) && forecast(app.who, shift) > db.limit * 60) infoHTML += para("预计排班超过月上限，仍可录用");
    if (app.status === "待筛选" && !expired(slotStart(shift))) {
      if (!conflict && occupied(shift) < shift.quota) actions += btn("录用本班", "hire", key);
      actions += btn("驳回", "reject", key, "secondary");
      if (occupied(shift) >= shift.quota) actions += btn("转入候补", "waitlist", key, "secondary");
    }
    if (app.status === "候补中" && occupied(shift) < shift.quota && !expired(slotStart(shift))) actions += btn("邀请补位", "invite", key);
    if (app.status === "请假待审" && !expired(slotStart(shift))) actions += btn("批准请假", "allow", key) + btn("驳回请假", "deny", key, "secondary");
    if (app.status === "已录用" && !expired(slotStart(shift))) actions += btn("发起调班", "move", key, "secondary");
    if (needsMakeup) actions += btn("核实未到岗", "absence", key, "secondary");
  } else {
    if (openApplication.includes(app.status)) actions += btn("撤回报名", "withdraw", key, "secondary");
    if (["已录用", "请假待审"].includes(app.status) && shift.date === today() && !expired(slotEnd(shift))) actions += btn("扫码签到", "punch", key);
    if (app.status === "已录用" && !expired(slotStart(shift))) actions += btn("申请请假", "leave", key, "secondary");
    if (app.status === "已签到" && shift.date === today()) actions += btn("扫码签退", "punch", key);
    if (needsMakeup) actions += btn("补报缺卡", "makeup", key, "secondary");
    if (app.status === "待接受" && !expired(slotStart(shift))) actions += btn("接受补位", "accept", key) + btn("婉拒", "decline", key, "secondary");
    for (const move of db.moves.filter(row => row.i === key && row.status === "待答复")) {
      actions += para("调至 " + info(sh(move.to))) + btn("同意调班", "moveYes", move.id) + btn("拒绝调班", "moveNo", move.id, "secondary");
    }
  }
  return card(staff ? app.who + " · " + vacancy.title : vacancy.title, infoHTML, shift.cancel ? "" : actions);
}

function studentHome(apps) {
  const todayApps = apps.filter(app => sh(app.sid).date === today() && working.includes(app.status));
  const pending = apps.filter(app => app.status === "待接受" || db.moves.some(move => move.i === akey(app) && move.status === "待答复"));
  const work = Object.entries(db.hours).filter(([, row]) => row.name === person() && row.status === "待学生确认");
  const anomalies = apps.filter(app => !db.hours[akey(app)] && assessment(app).flags.some(flag => flag.startsWith("缺")));
  const suggestions = db.jobs.filter(vacancy => db.shifts.some(shift => shift.job === vacancy.id && canApply(shift))).slice(0, 2);
  return '<div class="eyebrow">' + h(viewClock()) + '</div>' + title(person() + "，你好") +
    (todayApps.length ? hero("今日班次", job(sh(todayApps[0].sid).job).title, info(sh(todayApps[0].sid)) + " · " + job(sh(todayApps[0].sid).job).place,
      btn("查看今日班次", "page", "我的班次")) + todayApps.map(app => shiftCard(app)).join("") :
      hero("今日班次", "今天暂无排班", "在岗位大厅可选择适合的班次。", go("查看岗位", "岗位"))) +
    heading("我的待办") + (pending.map(app => shiftCard(app)).join("") +
      work.map(([key]) => card("待核对工时", para(info(sh(db.hours[key].sid))), btn("查看工时", "hourNotice", key, "secondary"))).join("") +
      anomalies.map(app => card("考勤异常", badgeList(assessment(app).flags) + para(info(sh(app.sid))), btn("补报缺卡", "makeup", akey(app)))).join("") || empty("暂无待处理事项。")) +
    heading("可报岗位") + (suggestions.map(vacancy => card(vacancy.title, para(vacancy.place + " · ¥" + vacancy.rate + " / 小时"), btn("查看班次", "job", vacancy.id, "secondary"))).join("") || empty("暂无开放报名的班次。"));
}

function applicableShifts(vacancy) {
  return db.shifts.filter(shift => shift.job === vacancy.id && canApply(shift) &&
    (!filters.date || shift.date === filters.date) &&
    (!filters.period || (shift.start < "12:00" ? "上午" : shift.start < "17:00" ? "下午" : "晚间") === filters.period));
}

function jobHall() {
  const fields = dayInput("具体日期", "date", filters.date, true) +
    select("时段", "period", any(["上午", "下午", "晚间"]), filters.period) +
    select("地点", "place", any(knownPlaces()), filters.place) +
    select("类别", "category", any(db.jobs.map(entry => entry.category)), filters.category);
  const jobs = db.jobs.filter(vacancy => (!filters.place || vacancy.place === filters.place) &&
    (!filters.category || vacancy.category === filters.category) && applicableShifts(vacancy).length);
  return title("岗位大厅") + filterForm(fields) + (jobs.map(vacancy =>
    card(vacancy.title, tag(vacancy.category) + para(ownerOf(vacancy) + " · " + vacancy.place) +
      para("¥" + vacancy.rate + " / 小时 · " + applicableShifts(vacancy).length + " 个可选班次"),
      btn("查看并选择班次", "job", vacancy.id))).join("") || empty("未找到符合条件的岗位。"));
}

function subsidyLabel(terms) {
  if (!terms.sub) return "本岗位按时薪计算";
  const rule = terms.subRule === "至少指定分钟" ? "核定工时满 " + terms.subMinimum + " 分钟" :
    terms.subRule === "有核定工时" ? "有核定工时" : "完成整班";
  return "每班补贴 ¥" + terms.sub + " · " + rule;
}

function jobDetails(vacancy, apps) {
  const student = studentInfo(person());
  const upcoming = applicableShifts(vacancy).sort((a,b) => slotStart(a).localeCompare(slotStart(b)));
  const items = upcoming.map(shift => {
    const existing = apps.find(app => app.sid === shift.id && [...openApplication, ...working].includes(app.status));
    const full = occupied(shift) >= shift.quota;
    return '<div class="card">' + (existing ? para(info(shift)) + tag(existing.status) :
      check(full ? "wait" : "shift", shift.id, (full ? "加入候补 · " : "") + info(shift))) +
      para("名额 " + shift.quota + " 人 · " + (full ? "已满" : "余 " + (shift.quota - occupied(shift)) + " 位")) +
      para("报名截止 " + applicationDeadline(shift).replace("T"," ")) + '</div>';
  });
  return title(vacancy.title) + hero(ownerOf(vacancy), "¥" + vacancy.rate + " / 小时", vacancy.place) + para(vacancy.desc) +
    para(subsidyLabel(vacancy)) + (vacancy.priority ? tag("同等条件优先考虑家庭经济困难学生") : "") +
    heading("选择报名班次") + para(person() + " · " + student.number + " · " + student.college) +
    (items.length ? '<form id="applyForm">' + items.join("") + field("报名说明（选填）","note","text","","maxlength=100") + submit("提交所选班次") + '</form>' : empty("当前筛选下暂无开放班次。"));
}

function studentShifts(apps) {
  const groups = {"报名中":openApplication, "已录用":["已录用","已签到","请假待审"], "已结束":["已签退","已撤回","已请假","未录用","已取消","已婉拒","已调班"]};
  const group = tab || "报名中";
  const mode = filters.mode || "全部";
  const date = filters.date || today();
  const first = mode === "按周" ? weekStart(date) : date;
  const last = mode === "按周" ? addDays(first, 6) : date;
  const rows = apps.filter(app => groups[group].includes(app.status) && (!filters.app || String(akey(app)) === filters.app) &&
    (mode === "全部" || sh(app.sid).date >= first && sh(app.sid).date <= last));
  return title("我的班次") + '<div class="chips">' + Object.keys(groups).map(key => btn(key,"tab",key,"chip "+(key===group?"active":""))).join("") + '</div>' +
    filterForm(select("视图", "mode", options(["全部","按日","按周"]), mode) + dayInput("日期", "date", date)) +
    (rows.map(app => shiftCard(app)).join("") || empty("当前分类没有班次。"));
}

function studentView() {
  const apps = mine();
  switch (page) {
    case "首页": return studentHome(apps);
    case "岗位": return jobHall();
    case "岗位详情": return jobDetails(job(focusJob), apps);
    case "我的班次": return studentShifts(apps);
    case "我的": return title(person()) + metrics([["有效班次", apps.filter(app => working.includes(app.status)).length], ["本月已确认", confirmedMinutes(person(), thisMonth()) + " 分钟"]]) +
      navCards([["考勤与工时","考勤与工时"],["我的结算","我的结算"],["消息中心","消息"],["制度与问答","制度与问答"],["个人资料","个人资料"]]);
    case "个人资料": return title(page) + para(studentInfo(person()).number) + para(studentInfo(person()).college) + para(profile(person()).contact || "暂无联系方式") + btn("编辑资料","profile");
    case "考勤与工时": return title(page) + apps.filter(app => working.includes(app.status) && !db.hours[akey(app)]).map(app => shiftCard(app)).join("") + hoursView("student");
    case "我的结算": return title(page) + filterForm(monthInput("筛选月份","month",filters.month || thisMonth())) + billView("student");
    case "消息": return title(page) + alerts();
    case "制度与问答": return title(page) + docsView(false) + (db.ai ?
      '<form id="questionForm">' + field("输入制度问题，例如怎么申请补卡", "question") + submit("提问") + '</form>' + btn("查询我的已确认工时","ask","","secondary") :
      empty("问答已关闭，仍可查阅制度原文。"));
    default: return "";
  }
}

function hoursView(role) {
  const month = filters.month || (role === "student" || filters.queue ? "" : thisMonth()), unitFilter = filters.unit;
  const rows = Object.entries(db.hours).filter(([key, row]) => {
    const shift = sh(row.sid), owner = ownerOf(job(shift.job));
    return (!month || monthOf(shift) === month) && (!unitFilter || owner === unitFilter) &&
      (role === "student" ? row.name === person() : role === "unit" ? owner === ownUnit() : true) &&
      (!filters.hour || key === filters.hour) && (!filters.queue || row.status==="待中心复核");
  });
  const form = role === "student" ? "" : filterForm(monthInput("结算月份", "month", month || thisMonth()) +
    (role === "center" ? select("用工单位", "unit", any(db.jobs.map(ownerOf)), unitFilter) : ""));
  let batch = false;
  const cards = rows.map(([key, row]) => {
    const shift = sh(row.sid), app = db.apps[Number(row.source || key)], vacancy = job(shift.job);
    const total = monthlyTotal(row.name, monthOf(shift)), excess = Math.max(0, total - db.limit * 60);
    let actions = "", extra = "";
    if (role === "student" && row.status === "待学生确认") actions = btn("确认工时","hourOK",key) + btn("申报额外工时","extra",key,"secondary") + btn("提出异议","issue",key,"secondary");
    if (role === "student" && !row.source && row.status === "已锁定" && db.bills[keyForBill(row.name,monthOf(shift))]?.status === "已定稿" &&
        !Object.values(db.hours).some(entry=>entry.source===key && entry.status!=="已锁定"))
      actions += btn("申报遗漏工时补结","lateHours",key,"secondary");
    if (role === "unit" && ["待单位审核","异议中","补卡待核"].includes(row.status)) actions = btn("核实并提交","unitHour",key);
    if (role === "center" && row.status === "待中心复核") {
      actions = btn("复核并锁定","lock",key);
      if (!excess) { batch = true; extra += check("hours", key, "选择此条批量复核"); }
    }
    if (role === "center") extra += para("当月实际累计 " + total + " 分钟 · 上限 " + db.limit * 60 + " 分钟") + (excess ? tag("超额 " + excess + " 分钟 · 需逐条核定", true) : "");
    return card(row.name + " · " + vacancy.title, (row.source ? tag("补结工时",true) : "") + tag(row.status) + para(info(shift) + " · " + ownerOf(vacancy)) +
      (app ? attendanceDetails(app) : "") + para("实际申报 " + row.actual + " 分钟 · " + (row.status === "已锁定" ? "中心核定 " : "当前记录 ") + row.minutes + " 分钟") +
      (row.reason ? para(row.reason) : "") + (row.opinion ? para("单位意见　" + row.opinion) : "") + (row.review ? para("复核意见　" + row.review) : "") + extra, actions);
  }).join("");
  return form + (cards ? (batch ? '<form id="lockForm">' + cards + submit("批量锁定所选工时") + '</form>' : cards) : empty("暂无符合条件的工时记录。"));
}

function billView(role) {
  const bills = Object.values(db.bills).filter(bill => (!filters.month || bill.month === filters.month) &&
    (role !== "student" || bill.name === person()) && (!filters.bill || bill.id === filters.bill)).sort((a,b) => b.month.localeCompare(a.month));
  const cards = bills.map(bill => {
    const items = role === "unit" ? bill.items.filter(item => item.owner === ownUnit()) : bill.items;
    if (!items.length) return "";
    const total = items.reduce((sum, item) => sum + item.cents + adjustmentTotal(bill,item), 0);
    const pending = db.appeals.some(entry => entry.bill === bill.id && entry.status !== "已裁定");
    const inPeriod = db.clock >= bill.published && !expired(bill.deadline);
    const lines = items.map(item => {
      const adjustment = adjustmentTotal(bill, item);
      const entries = db.adjustments.filter(entry => entry.bill === bill.id && String(entry.item) === String(item.id));
      const canAppeal = role === "student" && !item.closed && bill.status !== "已定稿" && inPeriod &&
        !db.appeals.some(entry => entry.bill === bill.id && String(entry.item) === String(item.id) && entry.status !== "已裁定");
      return card(item.title, para(item.owner + " · " + item.minutes + " 分钟 · ¥" + item.rate + " / 小时") +
        para("补贴 " + showMoney(item.sub) + "　小计 " + showMoney(item.cents)) +
        (adjustment ? para("调整后 " + showMoney(item.cents + adjustment)) : "") +
        entries.map(entry => para("调整 " + showMoney(entry.cents) + " · " + entry.reason)).join(""),
        canAppeal ? btn("提出申诉","appeal",JSON.stringify([bill.id,item.id]),"secondary") : "");
    }).join("");
    const canFinalize = role === "center" && bill.status !== "已定稿" && expired(bill.deadline) && !pending;
    if (role === "student" && db.clock < bill.published) return "";
    return card(bill.name + " · " + bill.month, tag(pending ? "申诉处理中" : bill.status !== "已定稿" && db.clock < bill.published ? "待公示" : bill.status) +
      '<div class="amount">' + showMoney(total) + '</div>' + para("公示 " + bill.published.replace("T"," ") + " 至 " + bill.deadline.replace("T"," ")) + lines,
      (canFinalize ? btn("结算定稿","finalize",bill.id) : "") +
      (role === "unit" && bill.status === "已定稿" ? btn("导出本单位清单","exportBill",bill.id) : ""));
  }).join("");
  const history = role === "student" ? db.appeals.filter(entry => entry.name === person()).map(entry =>
    card("我的申诉 · " + (entry.title || entry.owner || "岗位明细"), tag(entry.status) + para(entry.reason) + (entry.result ? para(entry.result) : ""))).join("") : "";
  return cards + history || empty("暂无已公示的个人结算单。");
}

function unitJobs() {
  return db.jobs.filter(vacancy => ownerOf(vacancy) === ownUnit());
}

function roster(shift, list, showFilters = true) {
  const choices = ["待筛选","候补中","待接受","已录用","已签到","已签退","未录用","已请假","已撤回","已取消","请假待审","已婉拒","已调班"];
  const rows = list.filter(app => (!shift || app.sid === shift.id) && (!filters.state || app.status === filters.state) &&
    (!filters.name || app.who.includes(filters.name)) && (!filters.shift || Number(filters.shift) === app.sid))
    .sort((a,b) => Number(Boolean(job(sh(b.sid).job).priority && studentInfo(b.who).hardship)) -
      Number(Boolean(job(sh(a.sid).job).priority && studentInfo(a.who).hardship)));
  return (showFilters ? filterForm(field("学生姓名", "name", "search", filters.name, "") +
    select("报名状态","state",any(choices),filters.state) +
    (!shift ? select("班次","shift",[["","全部"],...unitShifts().map(shift => [shift.id,job(shift.job).title+" · "+info(shift)])],filters.shift) : "")) : "") +
    (rows.map(app => shiftCard(app,true)).join("") || empty("没有符合条件的报名记录。"));
}

function employerView() {
  const apps = unitApps(), shifts = unitShifts(), jobs = unitJobs();
  switch (page) {
    case "工作台": {
      const current = shifts.filter(shift => !shift.cancel && shift.date === today());
      return title(mobile() ? "现场工作台" : "用工工作台") + hero(viewClock(),ownUnit(),"查看当日班次、空缺和待办",go("处理报名","报名与候补")) +
        metrics([["今日班次",current.length],["待筛选",apps.filter(app => app.status === "待筛选").length],["待批请假",apps.filter(app => app.status === "请假待审").length]]) +
        heading("班次安排") + '<div class="cols">' + shifts.filter(shift => job(shift.job).status === "已发布" || occupied(shift)).map(shift => card(job(shift.job).title,
          para(info(shift)) + tag(shift.cancel ? "已取消" : "空缺 " + (shift.quota-occupied(shift)) + " 人 / 共 " + shift.quota + " 人"), btn("查看名单","roster",shift.id,"secondary"))).join("") + '</div>';
    }
    case "事务": return title(page) + navCards([["请假审批与调班","请假与调班"],["工时审核","工时审核"],["取消班次","班次与排班"],["现场消息","单位消息"]]);
    case "单位消息": return title(page) + alerts();
    case "岗位管理": return title(page) + btn("新建岗位","newJob") + jobs.map(vacancy => {
      const released = ["已发布","已下架"].includes(vacancy.status);
      const canEdit = released || ["草稿","已退回"].includes(vacancy.status);
      return card(vacancy.title, tag(vacancy.status) + (vacancy.change ? tag("变更" + vacancy.change.status,true) : "") +
        para(vacancy.place+" · ¥"+vacancy.rate+"/小时") + para(vacancy.reason || vacancy.change?.reason || vacancy.desc),
        (canEdit && vacancy.change?.status !== "待审批" ? btn(released?"修改关键条件":"编辑岗位","editJob",vacancy.id,"secondary") : "") +
        (!released && canEdit ? btn("提交审批","submitJob",vacancy.id) : "") +
        (released ? btn(vacancy.status==="已发布"?"下架":"重新上架","toggleJob",vacancy.id,"secondary") : ""));
    }).join("");
    case "班次与排班": return title(page) + (!mobile() ? btn("批量新增班次","addShift") : "") +
      shifts.map(shift => card(job(shift.job).title, para(info(shift)) + tag(shift.cancel ? "已取消" : occupied(shift)+" / "+shift.quota+" 人"),
        !shift.cancel && !expired(slotStart(shift)) ? btn("取消班次","cancelShift",shift.id,"secondary") : "")).join("");
    case "班次名单": {
      const shift = sh(tab);
      return title(page) + para(info(shift)) + roster(shift, apps) + go("返回工作台","工作台");
    }
    case "报名与候补": return title(page) + roster(null, apps);
    case "请假与调班": return title(page) + apps.filter(app => ["请假待审","已录用","已请假"].includes(app.status)).map(app => shiftCard(app,true)).join("") +
      heading("调班答复") + (db.moves.filter(move => apps.includes(db.apps[move.i])).map(move => card(db.apps[move.i].who, para(info(sh(move.to))) + tag(move.status))).join("") || empty("暂无调班记录。"));
    case "现场考勤": {
      const date = filters.date || today();
      return title(page) + (!mobile() ? [...new Set([...jobs.map(vacancy => vacancy.place),...apps.map(app=>app.terms?.place).filter(Boolean)])].map(place =>
        card(place, tag("地点固定码") + para(placeCode(place)), btn("查看或打印二维码","showQR",place))).join("") : "") +
        filterForm(dayInput("考勤日期","date",date)) +
        shifts.filter(shift => shift.date === date && !shift.cancel).map(shift => {
          const list = apps.filter(app => app.sid === shift.id && working.includes(app.status));
          return card(job(shift.job).title, para(info(shift)) + para("应到 " + list.length + " 人 · 已签到 " + list.filter(app => assessment(app).marks.start).length + " 人") +
            list.map(app => shiftCard(app,true)).join(""));
        }).join("");
    }
    case "工时审核": return title(page) + hoursView("unit");
    case "本单位结算": return title(page) + billView("unit") +
      db.appeals.filter(entry => entry.status === "待单位核实" && entry.owner === ownUnit()).map(entry =>
        card("申诉核实 · "+entry.name,para(entry.title)+para(entry.reason),btn("提交核实意见","unitAppeal",entry.id))).join("");
    default: return "";
  }
}

function docsView(manage) {
  const set = manage ? db.docs : activeDocs();
  return set.map((doc, index) => card(doc.title, para("版本 " + doc.version + " · 生效 " + doc.effective) +
    details("查看制度原文", doc.clauses.map(clause => para(clause.number + "　" + clause.text)).join("")),
    manage ? btn("编辑制度条目","editDoc",index,"secondary") : "")).join("") || empty("暂无生效制度。");
}

function reportData(kind, month) {
  if (kind === "工时台账") return [["学生","岗位","单位","申报分钟","核定分钟","状态"], monthlyRows(null,month).map(([, row]) => {
    const vacancy = job(sh(row.sid).job);
    return [row.name,vacancy.title,ownerOf(vacancy),row.actual,row.minutes,row.status];
  })];
  if (kind === "单位用工" || kind === "单位班次明细") {
    const shifts = db.shifts.filter(shift => monthOf(shift) === month && !shift.cancel);
    if (kind === "单位班次明细") return [["单位","岗位","班次","名额","录用人次"],shifts.map(shift=>[
      ownerOf(job(shift.job)),job(shift.job).title,info(shift),shift.quota,occupied(shift)])];
    const groups = new Map();
    for (const shift of shifts) {
      const owner = ownerOf(job(shift.job));
      const row = groups.get(owner) || [owner,0,0,0];
      row[1]++;
      row[2] += shift.quota;
      row[3] += occupied(shift);
      groups.set(owner,row);
    }
    return [["单位","班次数","名额合计","已录用人次"],[...groups.values()]];
  }
  const rows = Object.values(db.bills).filter(bill => bill.month === month).flatMap(bill =>
    bill.items.map(item => [item.owner,bill.name,item.title,(item.cents+adjustmentTotal(bill,item))/100,bill.status]));
  const totals = new Map();
  for (const [owner,,,amount,status] of rows) if (status === "已定稿") totals.set(owner,(totals.get(owner)||0)+Math.round(amount*100));
  return [["单位","学生","岗位","金额（元）","状态"],[
    ...rows.map(([owner,name,title,amount,status]) => [owner,name,title,amount.toFixed(2),status]),
    ...[...totals].map(([owner,cents]) => [owner,"汇总","已定稿合计",(cents/100).toFixed(2),"已定稿"])
  ]];
}

function centerView() {
  const month = filters.month || thisMonth();
  switch (page) {
    case "审核工作台": {
      const counts = [
        ["学生认证","资格审核",db.regs.filter(entry => entry.kind==="学生" && entry.status==="待审核").length,"学生"],
        ["单位入驻","资格审核",db.regs.filter(entry => entry.kind==="用工方" && entry.status==="待审核").length,"用工方"],
        ["岗位审批","岗位审批",db.jobs.filter(vacancy => vacancy.status==="待审批" || vacancy.change?.status==="待审批").length,""],
        ["工时复核","工时复核",Object.values(db.hours).filter(row => row.status==="待中心复核").length,""],
        ["申诉处理","申诉与调整",db.appeals.filter(entry => entry.status!=="已裁定").length,""]
      ];
      return title(page) + hero("资助管理中心","业务审核","按待办类型进入对应记录") + '<div class="cols">' +
        counts.map(([label,target,count,kind]) => card(label, "", btn(count + " 件待处理","queue",JSON.stringify([target,kind]),"secondary"))).join("") + '</div>';
    }
    case "资格审核": return title(page) + filterForm(select("申请身份","kind",any(["学生","用工方"]),filters.kind)) + registrations();
    case "岗位审批": return title(page) + db.jobs.filter(vacancy=>!filters.queue || vacancy.status==="待审批" || vacancy.change?.status==="待审批").map(vacancy => {
      const change = vacancy.change?.status === "待审批";
      const terms = change ? vacancy.change.terms : vacancy;
      return card(terms.title,tag(change ? "关键条件变更待审批" : vacancy.status) +
        para(ownerOf(vacancy)+" · "+terms.place+" · ¥"+terms.rate+"/小时") + para(subsidyLabel(terms)) +
        (vacancy.priority ? tag("困难生同等条件优先") : ""),
        vacancy.status === "待审批" || change ? btn("审查并批准","approveJob",vacancy.id) + btn("退回","rejectJob",vacancy.id,"secondary") : "");
    }).join("");
    case "工时复核": return title(page) + hoursView("center");
    case "结算与公示": return title(page) + filterForm(monthInput("结算月份","month",month)) +
      btn("生成并公示个人月单","publish",month) + btn("生成补结明细","supplement",month,"secondary") +
      card("待核个人月单", para([...new Set(db.apps.filter(app=>monthOf(sh(app.sid))===month && working.includes(app.status)).map(app=>app.who))].filter(name => missingWork(name,month) || monthlyRows(name,month).some(([,row])=>row.status!=="已锁定")).join("、") || "暂无")) + billView("center");
    case "申诉与调整": return title(page) + (db.appeals.filter(entry=>!filters.queue || entry.status!=="已裁定").map(entry => card(entry.name + " · " + (entry.title || entry.owner || "结算明细"),
      tag(entry.status) + para(entry.reason) + (entry.opinion ? para("单位意见　"+entry.opinion) : "") +
      (entry.result ? para(entry.result) : ""),entry.status === "待中心裁定" ? btn("裁定申诉","resolve",entry.id) : "")).join("") || empty("暂无结算申诉。"));
    case "档案与报表": {
      const kind = filters.report || "工时台账";
      return title(page) + filterForm(monthInput("月份","month",month) +
        select("报表","report",options(["工时台账","单位用工","单位班次明细","酬金支出"]),kind)) + table(...reportData(kind,month)) +
        btn("导出报表","report",JSON.stringify([kind,month]));
    }
    case "制度与帮助": return title(page) + btn("新增制度条目","doc") + docsView(true) + heading("问答反馈") +
      (db.feedback.map(entry => card(entry.question, tag(entry.helpful ? "有帮助" : "待改进") + para(entry.note || "未填写补充说明"))).join("") || empty("暂无反馈。"));
    case "业务规则": return title(page) + metrics([["月工时上限",db.limit+" h"],["默认公示期",db.days+" 天"]]) +
      para("时薪档位　"+db.rates.map(rate=>rate+" 元/小时").join("、")) + btn("编辑业务参数","rules");
    default: return "";
  }
}

const accountNames = () => [...new Set([...Object.values(presets).map(([, ,name])=>name), ...db.regs.map(entry=>entry.name)])];
const roleLabels = () => [...new Set(Object.values(presets).map(([, role])=>role))];

function adminView() {
  switch (page) {
    case "系统工作台": return title(page) + hero("系统管理","运行概况","操作记录和本机演示数据") +
      metrics([["角色",4],["问答",db.ai?"开启":"关闭"],["操作记录",db.logs.length]]) +
      navCards([["查找或启停账号","账号管理"],["编辑角色菜单","角色与权限"],["查看操作记录","操作日志"]]);
    case "账号管理": return title(page) + filterForm(field("账号名称","name","search",filters.name,"")) +
      accountNames().filter(name => !filters.name || name.includes(filters.name)).map(name=>card(name,tag(db.disabled.includes(name)?"已停用":"启用中"),
        btn(db.disabled.includes(name)?"启用":"停用","toggleUser",name,"secondary") + btn("重置演示口令","resetPin",name,"secondary"))).join("");
    case "角色与权限": return title(page) + roleLabels().map(role => {
      const scope = ({学生:"本人",用工方:"本单位",资助管理中心:"全校业务",系统管理员:"系统配置"})[role];
      return card(role,para("数据范围　"+(db.permissions[role]?.readOnly?"只读 · ":"")+scope)+para("已隐藏 "+(db.permissions[role]?.hidden.length||0)+" 个页面"),
        btn("配置角色权限","permissions",role));
    }).join("");
    case "基础数据": return title(page) + btn("新增字典项","dict") + db.dict.map((entry,index)=>card(entry.name,tag(entry.type)+tag(entry.disabled?"停用":"启用"),
      btn("编辑","editDict",index,"secondary") + btn(entry.disabled?"启用":"停用","toggleDict",index,"secondary"))).join("");
    case "操作日志": {
      const rows = db.logs.filter(([actor,operation,at])=>(!filters.actor||actor.includes(filters.actor))&&
        (!filters.operation||operation.includes(filters.operation))&&(!filters.date||at?.startsWith(filters.date)));
      return title(page) + filterForm(field("操作人","actor","search",filters.actor,"")+
        field("操作关键字","operation","search",filters.operation,"")+dayInput("日期","date",filters.date,true)) +
        table(["时间","操作人","角色","操作"],rows.map(([actor,operation,at,role])=>[at?.replace("T"," ")||"—",actor,role||"—",operation]));
    }
    case "运行与维护": return title(page) +
      card("原型运行状态",tag("本机页面已加载")+para("演示时钟 "+viewClock())+para(db.jobs.length+" 个岗位 · "+db.logs.length+" 条操作记录")) +
      card("制度问答通道",tag(db.ai?"本地规则检索启用":"问答关闭")+para("远程模型 · 未配置　｜　备用模型 · 未配置"),
        btn(db.ai?"关闭问答":"开启问答","toggleAI","","secondary")) +
      card("数据备份",para("导出本机演示数据快照，可在此恢复。"),btn("导出备份","backup","","secondary")+btn("恢复备份","restore","","secondary"));
    default: return "";
  }
}
