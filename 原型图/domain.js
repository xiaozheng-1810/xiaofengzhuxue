"use strict";

const initialClock = "2026-11-27T11:40";
const today = () => db.clock.slice(0, 10);
const thisMonth = () => db.clock.slice(0, 7);
const minute = time => Number(time.slice(0, 2)) * 60 + Number(time.slice(3, 5));
const pad = value => String(value).padStart(2, "0");
const showMoney = cents => "¥" + (cents / 100).toFixed(2);
const monthOf = shift => shift.date.slice(0, 7);
const ownerOf = vacancy => vacancy.owner || unit;
const ownUnit = () => custom?.name || unit;
const registration = name => db.regs.find(entry => entry.name === name);
const profile = name => db.profiles[name] || {};
const studentInfo = name => ({
  number: registration(name)?.proof || (name === "林夏" ? "S26001" : name === "周宁" ? "S26002" : "—"),
  college: profile(name).college || registration(name)?.college || "信息工程学院",
  hardship: registration(name)?.hardship ?? (name === "周宁")
});
const working = ["已录用", "请假待审", "已签到", "已签退"];
const openApplication = ["待筛选", "候补中", "待接受"];
const keyForBill = (name, month) => month + "|" + name;
const slotStart = shift => shift.date + "T" + shift.start;
const slotEnd = shift => shift.date + "T" + shift.end;
const expired = (deadline, clock = db.clock) => Boolean(deadline && clock >= deadline);
const applicationDeadline = shift => [slotStart(shift),shift.closeAt || job(shift.job).deadline].sort()[0];
const knownPlaces = () => Object.keys(db.places).sort();
const placeCode = place => "XF-" + String(knownPlaces().includes(place) ? db.places[place] : "").padStart(4, "0");

function migrate(data) {
  Object.assign(data, {
    clock: data.clock || initialClock, places: data.places || {}, profiles: data.profiles || {},
    adjustments: data.adjustments || [], feedback: data.feedback || [], pins: data.pins || {},
    permissions: data.permissions || {}, rates: data.rates || [18, 20, 22]
  });
  data.dict = data.dict.map(item => typeof item === "string" ? {type:"单位类型", name:item} : item);
  for (const item of [{type:"岗位类别",name:"餐饮服务"},{type:"岗位类别",name:"场馆协助"},{type:"学院",name:"信息工程学院"}]) {
    if (!data.dict.some(value => value.type === item.type)) data.dict.push(item);
    else if (item.name === "场馆协助" && !data.dict.some(value => value.name === item.name)) data.dict.push(item);
  }
  const oldGuide = {
    title:"勤工助学操作说明（演示版）", version:"1.0", effective:"2026-11-01",
    clauses:[
      {number:"第 1 条", keywords:"报名 班次 周末 候补 报岗 兼职", text:"认证通过后，可在岗位详情选择具体班次报名；班次满员时可以申请候补。"},
      {number:"第 2 条", keywords:"签到 签退 打卡 补卡 忘记 考勤", text:"上下班使用同一工作地点二维码。漏打卡时，学生补报实际时间和原因，由用工方核实。"},
      {number:"第 3 条", keywords:"结算 酬金 工资 公示 申诉 发放", text:"学生从个人月结单公示起享有当期申诉期，可就具体岗位明细提交申诉。"},
      {number:"第 4 条", keywords:"请假 调班 缺席 换班", text:"已录用班次由用工方审批请假。调班在学生同意并通过名额与冲突检查后生效。"}
    ]
  };
  data.docs = data.docs.map(item => typeof item === "string" ? {...oldGuide, title:item} : item);
  for (const entry of data.jobs) {
    entry.category ||= "餐饮服务";
    entry.deadline ||= "2026-11-28T23:59";
    entry.version ||= 1;
    entry.subRule ||= "整班";
    entry.subMinimum ??= 60;
    if (!Object.hasOwn(data.places, entry.place)) Object.defineProperty(data.places,entry.place,{value:Object.keys(data.places).length+1,enumerable:true,configurable:true});
  }
  for (const entry of data.apps) {
    const shift = data.shifts.find(item => item.id === entry.sid);
    const vacancy = shift && data.jobs.find(item => item.id === shift.job);
    if (vacancy && working.includes(entry.status)) {
      entry.terms ||= employmentTerms(vacancy);
      entry.terms.place ||= vacancy.place;
    }
  }
  for (const [key, row] of Object.entries(data.hours)) {
    row.actual ??= row.minutes;
    if (row.status === "已锁定") row.lockedAt ||= initialClock;
  }
  for (const [oldKey, bill] of Object.entries(data.bills)) {
    bill.month ||= "2026-11";
    bill.id ||= keyForBill(bill.name, bill.month);
    bill.published ||= "2026-11-30T00:00";
    if (!bill.entries) bill.entries = Object.entries(data.hours).filter(([,row])=>row.name===bill.name && row.status==="已锁定" && data.shifts.find(shift=>shift.id===row.sid)?.date.startsWith(bill.month)).map(([key])=>key);
    bill.deadline = bill.deadline.replace(" ", "T");
    bill.items.forEach((item, index) => {
      item.id ??= index;
      if (item.cents === undefined) {
        item.cents = Math.round(item.amount * 100);
        item.sub = Math.round((item.sub || 0) * 100);
      }
    });
    if (oldKey !== bill.id) {
      data.bills[bill.id] = bill;
      delete data.bills[oldKey];
    }
  }
  for (const appeal of data.appeals) {
    appeal.bill ||= keyForBill(appeal.name, "2026-11");
    appeal.item ??= data.bills[appeal.bill]?.items[0]?.id;
    appeal.owner ||= data.bills[appeal.bill]?.items[0]?.owner;
  }
  return data;
}

function employmentTerms(vacancy) {
  return {
    job: vacancy.id, title: vacancy.title, owner: ownerOf(vacancy), rate: vacancy.rate, place: vacancy.place,
    sub: vacancy.sub, subRule: vacancy.subRule || "整班", subMinimum: vacancy.subMinimum || 60
  };
}

function weekStart(date) {
  const day = new Date(date + "T00:00:00Z");
  day.setUTCDate(day.getUTCDate() - (day.getUTCDay() + 6) % 7);
  return day.toISOString().slice(0, 10);
}

function addDays(timestamp, days) {
  const date = new Date(timestamp + (timestamp.length === 10 ? "T00:00Z" : "Z"));
  date.setUTCDate(date.getUTCDate() + days);
  return date.toISOString().slice(0, timestamp.length);
}

function canApply(shift) {
  const vacancy = job(shift.job);
  return vacancy.status === "已发布" && !shift.cancel && !expired(applicationDeadline(shift));
}

function assessment(app) {
  const shift = sh(app.sid);
  const marks = db.attendance[akey(app)] || {};
  const flags = [];
  if (marks.start && marks.start > shift.start) flags.push("迟到");
  if (marks.end && marks.end < shift.end) flags.push("早退");
  if (!shift.cancel && working.includes(app.status) && expired(slotEnd(shift))) {
    if (!marks.start) flags.push("缺签到");
    if (!marks.end) flags.push("缺签退");
  }
  return {marks, flags};
}

function forecast(name, target) {
  let minutes = minute(target.end) - minute(target.start);
  for (const app of db.apps) {
    const shift = sh(app.sid);
    if (app.who !== name || !working.includes(app.status) || shift.id === target.id ||
        shift.cancel || monthOf(shift) !== monthOf(target)) continue;
    minutes += minute(shift.end) - minute(shift.start);
  }
  return minutes;
}

function monthlyRows(name, month) {
  return Object.entries(db.hours).filter(([, row]) => (!name || row.name === name) && monthOf(sh(row.sid)) === month);
}

function confirmedMinutes(name, month) {
  return monthlyRows(name, month)
    .filter(([, row]) => ["待单位审核", "待中心复核", "已锁定"].includes(row.status))
    .reduce((sum, [, row]) => sum + row.minutes, 0);
}

function monthlyTotal(name, month) {
  return monthlyRows(name, month).reduce((sum, [, row]) => sum + row.actual, 0);
}

function missingWork(name, month) {
  return db.apps.some(app => {
    const shift = sh(app.sid);
    return app.who === name && working.includes(app.status) && !shift.cancel &&
      monthOf(shift) === month && (!expired(slotEnd(shift)) || !db.hours[akey(app)]);
  });
}

function postings(name, month, bill) {
  const rows = monthlyRows(name, month);
  const included = bill?.entries || (bill ? rows.filter(([, row]) => row.status === "已锁定").map(([key]) => key) : []);
  return rows.filter(([key]) => !included.includes(key));
}

function billCandidates(month, supplemental = false) {
  const names = [...new Set(monthlyRows(null, month).map(([, row]) => row.name))];
  return names.filter(name => {
    const bill = db.bills[keyForBill(name, month)];
    if (supplemental !== Boolean(bill) || bill && bill.status !== "已定稿" || missingWork(name, month)) return false;
    const rows = postings(name, month, bill);
    return rows.length > 0 && rows.every(([, row]) => row.status === "已锁定");
  });
}

function qualifiesForSubsidy(terms, row, shift) {
  if (terms.subRule === "有核定工时") return row.minutes > 0;
  if (terms.subRule === "至少指定分钟") return row.minutes >= terms.subMinimum;
  return row.minutes >= minute(shift.end) - minute(shift.start);
}

function calculateItems(rows) {
  const groups = new Map();
  for (const [key, row] of rows) {
    const shift = sh(row.sid);
    const terms = db.apps[Number(row.source || key)]?.terms || employmentTerms(job(shift.job));
    const groupKey = terms.job + "|" + terms.rate;
    if (!groups.has(groupKey)) groups.set(groupKey, {...terms, id:groupKey, sub:0, minutes:0, cents:0});
    const item = groups.get(groupKey);
    item.minutes += row.minutes;
    if (!row.source && qualifiesForSubsidy(terms, row, shift)) item.sub += Math.round(terms.sub * 100);
  }
  for (const item of groups.values()) item.cents = Math.round(item.minutes * Math.round(item.rate * 100) / 60) + item.sub;
  return [...groups.values()];
}

function adjustmentTotal(bill, item) {
  return db.adjustments.filter(entry => entry.bill === bill.id && String(entry.item) === String(item.id))
    .reduce((sum, entry) => sum + entry.cents, 0);
}

function pickedClause(question) {
  let best = null;
  const docs = activeDocs();
  for (const doc of docs) for (const clause of doc.clauses) {
    const score = clause.keywords.split(/\s+/).filter(word => word && question.includes(word)).length;
    if (score && (!best || score > best.score)) best = {doc, clause, score};
  }
  return best;
}

function activeDocs() {
  const docs = new Map();
  for (const item of [...db.docs].sort((a,b) => a.effective.localeCompare(b.effective) || db.docs.indexOf(a) - db.docs.indexOf(b))) {
    if (item.effective <= today()) docs.set(item.title, item);
  }
  return [...docs.values()];
}
