// 本地演示数据只存在于当前运行进程中，不连接业务服务。
import type { Message, Qualification, StudentForm } from './index'
import type { Invitation, LeaveRequest, ShiftChange, Shift } from './recruitment'
import type { Makeup, Extra, ExtraReview, Dispute, TimeInterval } from './attendance'
import type { Appeal, Settlement } from './settlement'
type Role = 'STUDENT' | 'EMPLOYER'
type Method = 'GET' | 'POST' | 'PATCH' | 'PUT'
let role: Role | undefined
let applicationStatus: 'PENDING' | 'HIRED' | 'REJECTED' | 'WAITLISTED' | undefined
let registration: Qualification | undefined
let invitation: Invitation | undefined
const leaves: LeaveRequest[] = []
const changes: ShiftChange[] = []
const makeups: Makeup[] = []
const extras: Extra[] = []
let dispute: Dispute | undefined
let baseMinutes = 180
let extraMinutes = 0
let onLeave = false
let missed = false
const timestamp = () => new Date().toISOString()
let checkInAt: string | undefined
let checkOutAt: string | undefined
let workStatus: 'PENDING_STUDENT' | 'PENDING_UNIT' | 'LOCKED' | 'DISPUTED' = 'PENDING_STUDENT'
let statement: Settlement | undefined
let appeal: Appeal | undefined
const mailbox: Record<Role, Message[]> = { STUDENT: [], EMPLOYER: [] }
let nextMessage = 1
function notify(to: Role, title: string, summary: string, target: Message['target']) {
  mailbox[to].unshift({ messageId: String(nextMessage++), type: target?.type ?? 'NOTICE',
    title, summary, target, createdAt: new Date().toISOString() })
}
const workTarget = { type: 'WORK_HOURS', id: 'demo-work' }

const now = new Date()
const date = (offset: number) => new Date(now.getTime() + offset * 3600000).toISOString()
const today = date(8).slice(0, 10)
const isToday = (row: Shift) => new Date(Date.parse(row.startAt) + 8*3600000).toISOString().startsWith(today)
const month = today.slice(0, 7)
const location = { locationId: 'demo-location', name: '图书馆服务台', address: '校园图书馆一层' }
const regular: Shift = { shiftId: 'demo-shift', postId: 'demo-post', startAt: date(2), endAt: date(5),
  applicationDeadlineAt: date(1), capacity: 3, remainingSeats: 2, status: 'OPEN', admission: 'APPLY' }
const standby: Shift = { ...regular, shiftId: 'standby', startAt: date(26), endAt: date(29),
  applicationDeadlineAt: date(24), remainingSeats: 0, admission: 'WAITLIST' }
const shifts = [regular, standby]
let shift = regular
const pendingLeave = () => leaves.find(row => row.status === 'PENDING')
const pendingChange = () => changes.find(row => row.status === 'PENDING')
const active = () => applicationStatus === 'HIRED' && !onLeave
const post = { postId: 'demo-post', postNo: 'DEMO001', title: '图书整理助理', categoryId: 'demo-category',
  description: '协助整理图书和维护阅览秩序。', unitName: '校园图书馆', location,
  hourlyRate: '20.00', hardshipPriority: false, shifts }
const page = (items: unknown[]) => ({ items, page: 1, pageSize: 20, total: items.length })
const application = () => ({ applicationId: 'demo-application', shiftId: shift.shiftId, postId: post.postId,
  kind: shift === standby ? 'WAITLIST' : 'REGULAR', status: applicationStatus, hasTimeConflict: false, submittedAt: date(0),
  student: { studentId: 'demo-student', displayName: '演示学生' } })
const assignment = () => ({ assignmentId: 'demo-assignment', applicationId: 'demo-application',
  shiftId: shift.shiftId, studentId: 'demo-student', displayName: '演示学生', status: onLeave ? 'LEAVE_APPROVED' : checkOutAt ? 'COMPLETED' : 'ACTIVE',
  termsVersion: 1, locationId: location.locationId, hourlyRate: '20.00' })
const myShift = () => ({ postTitle: post.title, location, application: application(), shift,
  assignment: applicationStatus === 'HIRED' ? assignment() : undefined,
  invitations: invitation ? [invitation] : [], leaveRequests: leaves, shiftChangeRequests: changes })
const attendance = () => ({ assignmentId: 'demo-assignment', shiftId: shift.shiftId, studentId: 'demo-student',
  startAt: shift.startAt, endAt: shift.endAt, checkInAt, checkOutAt: missed ? undefined : checkOutAt,
  effectiveCheckInAt: checkInAt, effectiveCheckOutAt: checkOutAt,
  makeupDeadlineAt: new Date(Date.parse(shift.endAt) + 48 * 3600000).toISOString(),
  status: checkOutAt ? 'VERIFIED' : missed ? 'NEEDS_REVIEW' : 'PARTIAL',
  flags: missed && !checkOutAt ? ['MISSING_OUT'] : [], makeupRequests: makeups })
const work = () => ({ workHoursId: 'demo-work', revisionId: 'demo-revision', assignmentId: 'demo-assignment',
  shiftId: shift.shiftId, studentId: 'demo-student', unitId: 'demo-unit', month,
  status: workStatus, inShiftMinutes: baseMinutes, extraMinutes,
  confirmedMinutes: ['PENDING_UNIT','LOCKED'].includes(workStatus) ? baseMinutes + extraMinutes : 0,
  ...(workStatus === 'LOCKED' ? { verifiedMinutes: baseMinutes + extraMinutes, finalPayableMinutes: baseMinutes + extraMinutes, lockType: 'NORMAL' } : {}),
  extras, dispute, history: [] })

export class DemoError extends Error {
  constructor(readonly status: number, readonly code: string, message: string) { super(message) }
}
function requireDemo(valid: unknown, message: string): asserts valid {
  if (!valid) throw new DemoError(400, 'INVALID_ARGUMENT', message)
}
function studentDetails(input: Record<string, unknown>): StudentForm & { collegeName: string } {
  const { fullName, studentNo, collegeId } = input
  requireDemo(typeof fullName === 'string' && fullName.trim() && typeof studentNo === 'string' && studentNo.trim()
    && collegeId === 'demo-college', '请填写完整的演示资料')
  return { fullName, studentNo, collegeId, collegeName: '演示学院' }
}
// 班内修正只取排班交集，额外时段只取班外部分。合并交叠区间后再计分钟。
function minutes(intervals: TimeInterval[], outside: boolean) {
  const start = Date.parse(shift.startAt)
  const end = Date.parse(shift.endAt)
  const ranges = intervals.flatMap(item => {
    const a = Date.parse(item.startAt)
    const b = Date.parse(item.endAt)
    requireDemo(a < b, '结束时间须晚于开始时间')
    return outside ? [[a, Math.min(b, start)], [Math.max(a, end), b]] : [[Math.max(a,start), Math.min(b,end)]]
  }).filter(([a,b]) => a < b).sort(([a],[b]) => a-b)
  let until = -Infinity
  let duration = 0
  for (const [a,b] of ranges) {
    duration += Math.max(0,b - Math.max(until,a))
    until = Math.max(until,b)
  }
  return Math.floor(duration / 60000)
}
function actor() {
  if (!role) throw new DemoError(401, 'UNAUTHENTICATED', '请先登录演示账号')
  return { accountId: role === 'STUDENT' ? 'demo-student' : 'demo-employer',
    displayName: role === 'STUDENT' ? '演示学生' : '演示用工方', roles: [role],
    permissions: role === 'EMPLOYER' ? ['employer.work-hours', 'employer.shifts', 'employer.settlement', 'employer.attendance'] : [], menus: [],
    qualificationStatus: role === 'STUDENT' && registration ? registration.status : 'APPROVED', ...(role === 'EMPLOYER' ? { unitId: 'demo-unit' } : {}),
    expiresAt: date(2) }
}

export async function demoRequest(path: string, method: Method, data?: object): Promise<unknown> {
  const url = path.split('?')[0] || ''
  const input = (data || {}) as Record<string, unknown>
  const query = Object.fromEntries((path.split('?')[1] || '').split('&').map(pair => {
    const [key, value] = pair.split('=')
    return [key, decodeURIComponent(value || '')]
  }))
  const sameMonth = !query.month || query.month === month
  if (url === '/auth/csrf') return { headerName: 'X-CSRF-TOKEN', token: 'local-demo' }
  if (url === '/auth/login' && method === 'POST') {
    if (input.password !== '123456' || !['student', 'employer'].includes(String(input.username))) {
      throw new DemoError(401, 'INVALID_CREDENTIALS', '演示账号或密码不正确')
    }
    role = input.username === 'student' ? 'STUDENT' : 'EMPLOYER'
    return actor()
  }
  if (url === '/auth/logout') { role = undefined; return null }
  if (url === '/auth/me') return actor()
  if (url === '/auth/registrations/student' && method === 'POST') {
    if (registration || applicationStatus) throw new DemoError(409, 'CONFLICT', '本次演练已有学生记录，请重新启动演练后注册')
    if (input.username !== 'student' || input.password !== '123456') throw new DemoError(400, 'INVALID_ARGUMENT', '请使用预填的演示账号')
    registration = { applicationId: 'demo-qualification', type: 'STUDENT', status: 'PENDING', submittedAt: timestamp(),
      student: studentDetails(input), history: [{ status: 'PENDING', at: timestamp() }] }
    return registration
  }
  if (url === '/dictionaries/post-categories') return [{ itemId: 'demo-category', code: 'SERVICE', name: '校园服务', active: true }]
  if (url === '/dictionaries/colleges') return [{ itemId: 'demo-college', code: 'DEMO', name: '演示学院', active: true }]
  if (url === '/posts/locations') return [location]
  if (url === '/posts') return page([post].filter(row =>
    (!query.keyword || [row.title, row.description, row.unitName].join(' ').includes(query.keyword)) &&
    (!query.categoryId || row.categoryId === query.categoryId) && (!query.locationId || row.location.locationId === query.locationId) &&
    shifts.some(item => (!query.from || Date.parse(item.endAt) > Date.parse(query.from)) && (!query.to || Date.parse(item.startAt) < Date.parse(query.to)))))
  if (url === '/posts/demo-post') return post
  if (!role) throw new DemoError(401, 'UNAUTHENTICATED', '请先登录演示账号')
  if (role === 'STUDENT' && registration) {
    if (url === '/me/qualification') return registration
    if (url === '/demo/qualification' && method === 'POST' && registration.status === 'PENDING') {
      registration.status = input.decision === 'RETURN' ? 'RETURNED' : 'APPROVED'
      registration.reviewReason = registration.status === 'RETURNED' ? '请核对学号并补交资料' : undefined
      registration.history.push({ at: timestamp(), status: registration.status, reason: registration.reviewReason })
      return registration
    }
    if (url === '/me/qualification/resubmit' && method === 'POST' && registration.status === 'RETURNED') {
      registration.student = studentDetails(input)
      registration.status = 'PENDING'
      registration.reviewReason = undefined
      registration.history.push({ at: timestamp(), status: 'PENDING' })
      return registration
    }
    if (registration.status !== 'APPROVED') throw new DemoError(403, 'QUALIFICATION_REQUIRED', '请先完成演示资格审核')
  }
  if ((url.startsWith('/employer/') && role !== 'EMPLOYER') ||
      (url.startsWith('/me/') && url !== '/me/qualification' && role !== 'STUDENT')) {
    throw new DemoError(403, 'FORBIDDEN', '当前演示身份无权访问')
  }
  const messages = mailbox[role]
  const unread = messages.filter(row => !row.readAt)
  if (url === '/messages') return page(query.unread === 'true' ? unread : messages)
  if (method === 'PATCH' && /^\/messages\/\d+\/read$/.test(url)) {
    const row = messages.find(item => item.messageId === url.split('/')[2])
    if (!row) throw new DemoError(404, 'NOT_FOUND', '消息不存在')
    row.readAt ||= new Date().toISOString()
    return row
  }
  if (url === '/me/dashboard') {
    const todos = []
    if (invitation?.status === 'PENDING') todos.push({type:'WAITLIST_INVITATION',count:1})
    if (pendingChange()) todos.push({type:'SHIFT_CHANGE',count:1})
    if (checkOutAt && workStatus === 'PENDING_STUDENT') todos.push({type:'WORK_HOURS_CONFIRM',count:1})
    return { today, shifts: active() && isToday(shift) ? [myShift()] : [], todos, unreadMessages: unread.length }
  }
  if (url === '/employer/dashboard') {
    const todos = []
    if (applicationStatus === 'PENDING') todos.push({ type: 'APPLICATION', count: 1 })
    if (applicationStatus === 'WAITLISTED' && invitation?.status !== 'PENDING') todos.push({type:'WAITLIST',count:1})
    if (pendingLeave()) todos.push({type:'LEAVE_REVIEW',count:1})
    if (makeups.some(row => row.status === 'PENDING')) todos.push({type:'MAKEUP_REVIEW',count:1})
    if (workStatus === 'PENDING_UNIT') todos.push({ type: 'WORK_HOURS_AUDIT', count: 1 })
    if (appeal?.status === 'PENDING_UNIT') todos.push({ type: 'APPEAL_UNIT_REVIEW', count: 1 })
    return { today, shifts: shifts.filter(isToday), vacancyCount: shifts.reduce((sum,row) => sum + row.remainingSeats,0), activePostCount: 1, todos, unreadMessages: unread.length }
  }
  if (url === '/applications' && method === 'POST') {
    if (role !== 'STUDENT') throw new DemoError(403, 'FORBIDDEN', '请使用学生演示账号报名')
    if (applicationStatus && applicationStatus !== 'REJECTED') throw new DemoError(400, 'INVALID_ARGUMENT', '该班次已报名')
    requireDemo(input.postId === post.postId && Array.isArray(input.shiftIds) && input.shiftIds.length === 1 &&
      input.shiftIds[0] === regular.shiftId, '请选择可报名的班次')
    shift = regular
    applicationStatus = 'PENDING'
    notify('EMPLOYER', '收到新报名', post.title, { type: 'APPLICATION', id: 'demo-application', shiftId: shift.shiftId })
    return [{ key: shift.shiftId, code: 'OK', message: '报名已提交', data: application() }]
  }
  if (url === '/applications/demo-application/withdraw' && method === 'POST') {
    if (role !== 'STUDENT' || !['PENDING','WAITLISTED'].includes(applicationStatus || '')) throw new DemoError(403, 'FORBIDDEN', '当前无法撤回报名')
    invitation = undefined
    const withdrawn = { ...application(), status: 'WITHDRAWN' }
    applicationStatus = undefined
    return withdrawn
  }
  if (url === '/me/shifts') {
    const view = applicationStatus === 'PENDING' || applicationStatus === 'WAITLISTED' ? 'APPLYING' : active() && !checkOutAt ? 'ASSIGNED' : 'ENDED'
    return page(applicationStatus && (!query.view || query.view === view) ? [myShift()] : [])
  }
  if (url.startsWith('/me/shifts/') && applicationStatus && shifts.some(row => url === '/me/shifts/' + row.shiftId)) return myShift()
  if (url === '/employer/shifts') return page(shifts)
  if (url === '/employer/dashboard/shifts') return page([shift])
  const selected = shifts.find(row => url.startsWith('/employer/shifts/' + row.shiftId + '/'))
  if (selected && url.endsWith('/roster')) return { shift:selected, roster: page(selected === shift && applicationStatus === 'HIRED' ? [assignment()] : []) }
  if (selected && url.endsWith('/applications')) return page(selected === shift && applicationStatus && (!query.status || query.status === applicationStatus) ? [application()] : [])
  const target = { type:'APPLICATION', id:'demo-application', applicationId:'demo-application', shiftId:shift.shiftId }
  if (url === '/shifts/standby/waitlist' && method === 'POST') {
    requireDemo(role === 'STUDENT' && (!applicationStatus || applicationStatus === 'REJECTED'), '本次演练已有报名，请先撤回或重新启动')
    shift = standby
    applicationStatus = 'WAITLISTED'
    // 模拟另一名学生请假，释放一个名额。
    standby.remainingSeats = 1
    notify('EMPLOYER','候补班次出现空缺','请发送补位邀请',{...target,shiftId:shift.shiftId})
    return application()
  }
  if (url === '/employer/shifts/standby/invitations' && method === 'POST') {
    requireDemo(applicationStatus === 'WAITLISTED' && invitation?.status !== 'PENDING' &&
      Array.isArray(input.applicationIds) && input.applicationIds.includes(target.id), '无可邀请的候补学生')
    invitation = { invitationId:'invite', applicationId:target.id, shiftId:shift.shiftId, status:'PENDING', expiresAt:shift.startAt }
    notify('STUDENT','收到补位邀请',post.title,target)
    return [{ key:target.id, code:'OK', data:invitation, message:'已邀请' }]
  }
  if (url === '/me/invitations') return page(invitation?.status === 'PENDING' ? [invitation] : [])
  if (url === '/invitations/invite/respond' && method === 'POST') {
    requireDemo(role === 'STUDENT' && invitation?.status === 'PENDING' && Date.parse(invitation.expiresAt) > Date.now()
      && shift.remainingSeats > 0, '邀请已失效')
    const accepted = input.decision === 'ACCEPT'
    invitation.status = accepted ? 'ACCEPTED' : 'DECLINED'
    invitation.respondedAt = timestamp()
    if (accepted) { applicationStatus = 'HIRED'; shift.remainingSeats-- }
    notify('EMPLOYER', accepted ? '学生已接受补位' : '学生已拒绝补位',post.title,target)
    return { invitation, assignment:accepted ? assignment() : undefined, warnings:[] }
  }
  const matches = (status: string, id: string) => (!query.status || query.status === status) && (!query.shiftId || query.shiftId === id)
  if (url === '/employer/leave-requests') return page(leaves.filter(row => matches(row.status,row.shiftId)))
  if (url === '/me/shift-change-requests' || url === '/employer/shift-change-requests')
    return page(changes.filter(row => matches(row.status,row.fromShift.shiftId)))
  if (method === 'POST' && (url === '/me/assignments/demo-assignment/leave-requests' ||
      url === '/employer/assignments/demo-assignment/shift-change-requests')) {
    requireDemo(active() && !checkInAt && Date.parse(shift.startAt) > Date.now() && !pendingLeave() && !pendingChange(), '当前无法申请，请检查待处理事项和班次时间')
    requireDemo(typeof input.reason === 'string' && input.reason.trim(), '请填写原因')
    const common = { assignmentId:'demo-assignment', reason:input.reason, submittedAt:timestamp(), status:'PENDING' as const }
    if (role === 'STUDENT') {
      const row = { ...common, requestId:'leave-' + leaves.length, shiftId:shift.shiftId }
      leaves.push(row)
      notify('EMPLOYER','收到请假申请',row.reason,target)
      return row
    }
    const toShift = shifts.find(row => row.shiftId === input.targetShiftId)
    requireDemo(toShift && toShift !== shift && Date.parse(toShift.startAt) > Date.now(), '请重新选择目标班次')
    requireDemo(toShift.remainingSeats > 0, '目标班次已满')
    const row = { ...common, requestId:'move-' + changes.length, fromShift:shift, toShift,
      expiresAt:shift.startAt < toShift.startAt ? shift.startAt : toShift.startAt }
    changes.push(row)
    notify('STUDENT','请答复调班请求',row.reason,target)
    return row
  }
  const leave = pendingLeave()
  if (leave && method === 'POST' && url === '/employer/leave-requests/' + leave.requestId + '/review') {
    requireDemo(!checkInAt && active() && Date.now() < Date.parse(shift.startAt), '当前班次不可审批请假')
    onLeave = input.decision === 'APPROVE'
    if (onLeave) shift.remainingSeats++
    leave.status = onLeave ? 'APPROVED' : 'REJECTED'
    leave.reviewedAt = timestamp()
    notify('STUDENT',onLeave ? '请假已批准' : '请假未通过',leave.reason,target)
    return leave
  }
  const change = pendingChange()
  if (change && method === 'POST' && url === '/shift-change-requests/' + change.requestId + '/respond') {
    requireDemo(role === 'STUDENT' && !checkInAt && active() && Date.now() < Date.parse(change.expiresAt), '调班请求已失效')
    if (input.decision === 'ACCEPT') {
      requireDemo(change.toShift.remainingSeats > 0, '目标班次已满')
      shift.remainingSeats++
      shift = change.toShift
      shift.remainingSeats--
      change.status = 'ACCEPTED'
    } else change.status = 'DECLINED'
    change.respondedAt = timestamp()
    notify('EMPLOYER',change.status === 'ACCEPTED' ? '学生已接受调班' : '学生保留原班',post.title,{...target,shiftId:shift.shiftId})
    return { request:change, assignment:assignment(), warnings:[] }
  }
  if (url === '/applications/demo-application/approve' && method === 'POST') {
    if (role !== 'EMPLOYER') throw new DemoError(403, 'FORBIDDEN', '请使用用工方演示账号审核')
    if (applicationStatus !== 'PENDING') throw new DemoError(409, 'CONFLICT', '当前没有待处理的报名')
    const target = { type: 'APPLICATION', id: 'demo-application', shiftId: shift.shiftId, applicationId: 'demo-application' }
    if (input.decision === 'REJECT') {
      applicationStatus = 'REJECTED'
      notify('STUDENT', '报名未录用', post.title, target)
      return { application: application(), warnings: [] }
    }
    if (input.decision !== 'HIRE') throw new DemoError(400, 'INVALID_ARGUMENT', '请选择录用结果')
    applicationStatus = 'HIRED'
    shift.remainingSeats--
    // 普通录用场景中，次日班次模拟腾出一个可调入的名额。
    standby.remainingSeats = 1
    notify('STUDENT', '报名已录用', post.title + ' · 请到图书馆服务台打卡', target)
    return { application: application(), assignment: assignment(), warnings: [] }
  }
  if (url === '/check-ins/matches' && method === 'POST') {
    if (role !== 'STUDENT' || !active() || missed || input.qrToken !== 'LOCAL-DEMO-LOCATION') return { candidates: [], requiresSelection: false }
    return { candidates: [{ assignmentId: 'demo-assignment', shiftId: shift.shiftId,
      postTitle: post.title, startAt: shift.startAt, endAt: shift.endAt, locationName: location.name }], requiresSelection: false }
  }
  if (url === '/check-ins' && method === 'POST') {
    if (role !== 'STUDENT' || !active() || missed) throw new DemoError(403, 'FORBIDDEN', '请检查录用、请假和补报状态')
    requireDemo(!pendingLeave() && !pendingChange(), '请先处理请假或调班申请')
    if (input.action === 'CHECK_IN') checkInAt ||= shift.startAt
    else if (input.action === 'CHECK_OUT') {
      if (!checkInAt) throw new DemoError(400, 'INVALID_ARGUMENT', '演示流程请先签到')
      if (!checkOutAt) notify('STUDENT', '请确认工时', '图书整理助理 · 演示工时 180 分钟', workTarget)
      checkOutAt ||= shift.endAt
    } else throw new DemoError(400, 'INVALID_ARGUMENT', '请选择签到或签退')
    return { action: input.action, recordedAt: input.action === 'CHECK_IN' ? checkInAt : checkOutAt, attendance: attendance() }
  }
  if (url === '/demo/missed-checkout' && method === 'POST') {
    requireDemo(role === 'STUDENT' && checkInAt && !checkOutAt && !missed, '请先签到，已有漏卡请进入我的考勤处理')
    missed = true
    // 将整个样例班次移到过去，进入补报窗口，无需修改设备时间。
    const end = Math.floor(Date.now()/60000)*60000 - 3600000
    shift.endAt = new Date(end).toISOString()
    shift.startAt = new Date(end - 180*60000).toISOString()
    checkInAt = shift.startAt
    return attendance()
  }
  if (url === '/me/assignments/demo-assignment/makeup-requests' && method === 'POST') {
    requireDemo(missed && !checkOutAt && !makeups.some(row => row.status === 'PENDING') &&
      Date.now() < Date.parse(attendance().makeupDeadlineAt), '当前不能补报')
    requireDemo(input.action === 'CHECK_OUT' && typeof input.occurredAt === 'string' &&
      Date.parse(input.occurredAt) > Date.parse(shift.startAt) && Date.parse(input.occurredAt) <= Date.now()
      && typeof input.reason === 'string' && input.reason.trim(), '请核对离岗时间和原因')
    const row: Makeup = { makeupId:'makeup-' + makeups.length, assignmentId:'demo-assignment', action:'CHECK_OUT',
      occurredAt:input.occurredAt, reason:input.reason, status:'PENDING', submittedAt:timestamp() }
    makeups.push(row)
    notify('EMPLOYER','请核实补签退',row.reason,target)
    return row
  }
  if (url === '/employer/makeup-requests') return page(makeups.filter(row => matches(row.status,shift.shiftId)))
  const makeup = makeups.find(row => url === '/employer/makeup-requests/' + row.makeupId + '/review')
  if (makeup && method === 'POST') {
    requireDemo(makeup.status === 'PENDING', '该申请已处理')
    makeup.reviewedAt = timestamp()
    if (input.decision === 'APPROVE') {
      makeup.status = 'APPROVED'
      checkOutAt = makeup.occurredAt
      baseMinutes = minutes([{startAt:shift.startAt,endAt:checkOutAt}], false)
      notify('STUDENT','补卡已核实','请确认工时',workTarget)
    } else {
      requireDemo(typeof input.reason === 'string' && input.reason.trim(), '请填写驳回理由')
      makeup.status = 'REJECTED'
      makeup.reviewReason = input.reason
      notify('STUDENT','补卡已驳回',input.reason,{type:'ATTENDANCE',id:'demo-assignment'})
    }
    return { request:makeup, attendance:attendance() }
  }
  if (url === '/me/attendances') return page(checkInAt ? [attendance()] : [])
  if (url === '/me/attendances/demo-assignment' && checkInAt) return attendance()
  if (selected && url.endsWith('/attendances')) return page(selected === shift && checkInAt ? [attendance()] : [])
  if (url === '/me/work-hours' || url === '/employer/work-hours') return page(checkOutAt && sameMonth && (!query.status || query.status === workStatus) ? [work()] : [])
  if (url === '/work-hours/demo-work' && checkOutAt) return work()
  if (url === '/work-hours/demo-work/extra-requests' && method === 'POST') {
    requireDemo(role === 'STUDENT' && checkOutAt && workStatus === 'PENDING_STUDENT', '仅可在确认前申报')
    requireDemo(typeof input.startAt === 'string' && typeof input.endAt === 'string' &&
      typeof input.reason === 'string' && input.reason.trim(), '请填写时间和原因')
    const row: Extra = { extraId:'extra-' + extras.length,startAt:input.startAt,endAt:input.endAt,reason:input.reason }
    requireDemo(minutes([...extras,row],true) > minutes(extras,true),'该时段未增加班外工时')
    extras.push(row)
    return row
  }
  if (url === '/work-hours/demo-work/disputes' && method === 'POST') {
    requireDemo(role === 'STUDENT' && checkOutAt && workStatus === 'PENDING_STUDENT' &&
      typeof input.reason === 'string' && input.reason.trim(),'当前不可提交异议')
    dispute = { disputeId:'dispute', status:'OPEN', reason:input.reason, submittedAt:timestamp() }
    workStatus = 'DISPUTED'
    notify('EMPLOYER','工时异议待处理',dispute.reason,workTarget)
    return dispute
  }
  if (url === '/work-hours/demo-work/disputes/dispute/resolve' && method === 'POST') {
    requireDemo(role === 'EMPLOYER' && dispute?.status === 'OPEN' && typeof input.opinion === 'string' &&
      input.opinion.trim(),'请核对异议并填写意见')
    if (Array.isArray(input.correctedIntervals) && input.correctedIntervals.length)
      baseMinutes = minutes(input.correctedIntervals,false)
    dispute = { ...dispute, status:'RESOLVED', opinion:input.opinion, resolvedAt:timestamp() }
    workStatus = 'PENDING_STUDENT'
    notify('STUDENT','异议已处理，请重新确认',input.opinion,workTarget)
    return work()
  }
  if (url === '/work-hours/demo-work/confirm' && method === 'POST' && checkOutAt) {
    if (role !== 'STUDENT' || workStatus !== 'PENDING_STUDENT') throw new DemoError(403, 'FORBIDDEN', '当前不能确认工时')
    workStatus = 'PENDING_UNIT'
    notify('EMPLOYER', '工时待审核', '演示学生已确认 ' + baseMinutes + ' 分钟', workTarget)
    return work()
  }
  if (url === '/work-hours/demo-work/audit' && method === 'POST' && checkOutAt) {
    if (role !== 'EMPLOYER' || workStatus !== 'PENDING_UNIT') throw new DemoError(403, 'FORBIDDEN', '当前不能审核工时')
    const reviews = (input.extraReviews ?? []) as ExtraReview[]
    const reviewed = extras.map(row => {
      const review = reviews.find(item => item.extraId === row.extraId)
      requireDemo(review && (review.decision === 'APPROVE' ? review.approvedIntervals?.length : review.reason?.trim()),'请逐条核实额外工时')
      const approvedIntervals = review.decision === 'APPROVE' ? review.approvedIntervals ?? [] : []
      requireDemo(approvedIntervals?.every(item => Date.parse(item.startAt) >= Date.parse(row.startAt) &&
        Date.parse(item.endAt) <= Date.parse(row.endAt)), '核定时间应在申报范围内')
      return { ...row, employerDecision:review.decision, centerDecision:review.decision, approvedIntervals }
    })
    extraMinutes = minutes(reviewed.flatMap(row => row.approvedIntervals),true)
    extras.splice(0,extras.length,...reviewed)
    workStatus = 'LOCKED'
    const published = Date.now()
    const payableMinutes = work().finalPayableMinutes!
    const wages = (payableMinutes * Number(post.hourlyRate) / 60).toFixed(2)
    const totals = { payableMinutes, wages, subsidyAmount: '0.00', amount: wages }
    statement = { statementId: 'demo-statement', studentId: 'demo-student', month, status: 'PUBLISHED',
      totals, adjustments: [], supplements: [],
      lines: [{ lineId: 'demo-line', unitId: 'demo-unit', postId: post.postId, postTitle: post.title, hourlyRate: post.hourlyRate, ...totals }],
      publication: { kind: 'STATEMENT', id: 'demo-statement', publicationId: 'demo-publication',
        publishedAt: new Date(published).toISOString(), appealDeadlineAt: new Date(published + 72 * 3600000).toISOString() } }
    notify('STUDENT', '月结单已公示', month + ' · ' + wages + ' 元，点击核对明细', { type: 'SETTLEMENT', id: statement.statementId })
    return work()
  }
  if (url === '/me/work-hours/confirmed-summary') return { month: query.month || month, confirmedMinutes: sameMonth ? work().confirmedMinutes : 0 }
  if (url === '/me/settlements' || url === '/employer/settlements') return page(statement && sameMonth ? [statement] : [])
  if (statement && url === '/settlement-statements/' + statement.statementId) return statement
  if (url === '/appeals' && method === 'GET') return page(appeal && sameMonth &&
    (!query.status || query.status === appeal.status) && (!query.statementId || query.statementId === appeal.statementId) ? [appeal] : [])
  if (url === '/appeals' && method === 'POST') {
    if (role !== 'STUDENT') throw new DemoError(403, 'FORBIDDEN', '仅学生可申诉')
    const publication = statement?.publication
    if (!statement || !publication || input.publicationId !== publication.publicationId || input.lineId !== 'demo-line' ||
        typeof input.reason !== 'string' || !input.reason.trim()) throw new DemoError(400, 'INVALID_ARGUMENT', '请核对明细和申诉原因')
    if (Date.now() >= Date.parse(publication.appealDeadlineAt) || appeal) throw new DemoError(409, 'CONFLICT', '申诉已截止或已提交')
    appeal = { appealId: 'demo-appeal', statementId: statement.statementId, publicationId: publication.publicationId,
      lineId: input.lineId, unitId: 'demo-unit', reason: input.reason.trim(), status: 'PENDING_UNIT', submittedAt: new Date().toISOString() }
    notify('EMPLOYER', '结算申诉待核实', post.title, { type: 'APPEAL', id: appeal.appealId })
    return appeal
  }
  if (appeal && url === '/appeals/' + appeal.appealId) return appeal
  if (appeal && url === '/appeals/' + appeal.appealId + '/unit-review' && method === 'POST') {
    if (role !== 'EMPLOYER') throw new DemoError(403, 'FORBIDDEN', '请切换用工方核实')
    if (appeal.status !== 'PENDING_UNIT' || typeof input.opinion !== 'string' || !input.opinion.trim())
      throw new DemoError(400, 'INVALID_ARGUMENT', '请核对申诉状态和核实意见')
    appeal = { ...appeal, unitOpinion: input.opinion.trim(), status: 'DECIDED', decision: 'UPHOLD',
      decisionReason: '模拟中心裁定：按已核定的 ' + (baseMinutes + extraMinutes) + ' 分钟维持原结算金额。', decidedAt: new Date().toISOString() }
    notify('STUDENT', '申诉已裁定', '模拟中心维持原结算金额', { type: 'APPEAL', id: appeal.appealId })
    return appeal
  }
  if (url === '/ai/answers/demo-answer/feedback' && method === 'POST') return null
  if (url === '/me/qualification') return { applicationId: 'demo-qualification', type: role, status: 'APPROVED',
    submittedAt: date(-24), history: [{ status: 'APPROVED', at: date(-24) }],
    ...(role === 'STUDENT' ? { student: { fullName: '演示学生', studentNo: 'DEMO001', collegeId: 'demo-college', collegeName: '演示学院' } }
      : { employer: { unitName: '校园图书馆', unitTypeCode: 'SCHOOL', contactName: '演示用工方', contactPhone: '', hasProof: false } }) }
  if (url === '/employer/overtime-cases' || url === '/help/documents') return page([])
  throw new DemoError(501, 'DEMO_UNAVAILABLE', '该功能的本地演示尚未开放')
}
