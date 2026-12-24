// 本地演示数据只存在于当前运行进程中，不连接业务服务。
type Role = 'STUDENT' | 'EMPLOYER'
type Method = 'GET' | 'POST' | 'PATCH' | 'PUT'
let role: Role | undefined
let applicationStatus: 'PENDING' | 'HIRED' | undefined
let checkInAt: string | undefined
let checkOutAt: string | undefined
let workStatus: 'PENDING_STUDENT' | 'PENDING_UNIT' | 'PENDING_CENTER' = 'PENDING_STUDENT'

const now = new Date()
const date = (offset: number) => new Date(now.getTime() + offset * 3600000).toISOString()
const month = now.toISOString().slice(0, 7)
const location = { locationId: 'demo-location', name: '图书馆服务台', address: '校园图书馆一层' }
const shift = { shiftId: 'demo-shift', postId: 'demo-post', startAt: date(2), endAt: date(5),
  applicationDeadlineAt: date(1), capacity: 3, remainingSeats: 2, status: 'OPEN', admission: 'APPLY' }
const post = { postId: 'demo-post', postNo: 'DEMO001', title: '图书整理助理', categoryId: 'demo-category',
  description: '协助整理图书和维护阅览秩序。', unitName: '校园图书馆', location,
  hourlyRate: '20.00', hardshipPriority: false, shifts: [shift] }
const page = (items: unknown[]) => ({ items, page: 1, pageSize: 20, total: items.length })
const application = () => ({ applicationId: 'demo-application', shiftId: shift.shiftId, postId: post.postId,
  kind: 'REGULAR', status: applicationStatus, hasTimeConflict: false, submittedAt: date(0),
  student: { studentId: 'demo-student', displayName: '演示学生' } })
const assignment = () => ({ assignmentId: 'demo-assignment', applicationId: 'demo-application',
  shiftId: shift.shiftId, studentId: 'demo-student', displayName: '演示学生', status: 'ACTIVE',
  termsVersion: 1, locationId: location.locationId, hourlyRate: '20.00' })
const myShift = () => ({ postTitle: post.title, location, application: application(), shift,
  assignment: applicationStatus === 'HIRED' ? assignment() : undefined,
  invitations: [], leaveRequests: [], shiftChangeRequests: [] })
const attendance = () => ({ assignmentId: 'demo-assignment', shiftId: shift.shiftId, studentId: 'demo-student',
  startAt: shift.startAt, endAt: shift.endAt, checkInAt, checkOutAt, makeupDeadlineAt: date(48),
  status: checkOutAt ? 'VERIFIED' : 'PARTIAL', flags: [], makeupRequests: [] })
const work = () => ({ workHoursId: 'demo-work', revisionId: 'demo-revision', assignmentId: 'demo-assignment',
  shiftId: shift.shiftId, studentId: 'demo-student', unitId: 'demo-unit', month,
  status: workStatus, inShiftMinutes: 180, extraMinutes: 0, confirmedMinutes: 180,
  extras: [], history: [] })

export class DemoError extends Error {
  constructor(readonly status: number, readonly code: string, message: string) { super(message) }
}
function actor() {
  if (!role) throw new DemoError(401, 'UNAUTHENTICATED', '请先登录演示账号')
  return { accountId: role === 'STUDENT' ? 'demo-student' : 'demo-employer',
    displayName: role === 'STUDENT' ? '演示学生' : '演示用工方', roles: [role],
    permissions: ['employer.work-hours', 'employer.shifts'], menus: [],
    qualificationStatus: 'APPROVED', ...(role === 'EMPLOYER' ? { unitId: 'demo-unit' } : {}),
    expiresAt: date(2) }
}

export async function demoRequest(path: string, method: Method, data?: object): Promise<unknown> {
  const url = path.split('?')[0] || ''
  const input = (data || {}) as Record<string, unknown>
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
  if (url === '/dictionaries/post-categories') return [{ itemId: 'demo-category', code: 'SERVICE', name: '校园服务', active: true }]
  if (url === '/dictionaries/colleges') return [{ itemId: 'demo-college', code: 'DEMO', name: '演示学院', active: true }]
  if (url === '/posts/locations') return [location]
  if (url === '/posts') return page([post])
  if (url === '/posts/demo-post') return post
  actor()
  if (url === '/me/dashboard') return { today: month + ' · 演示数据', shifts: applicationStatus === 'HIRED' ? [myShift()] : [],
    todos: [], unreadMessages: 0 }
  if (url === '/employer/dashboard') return { today: month + ' · 演示数据', shifts: [shift], vacancyCount: 2,
    activePostCount: 1, todos: applicationStatus === 'PENDING' ? [{ type: 'APPLICATION', count: 1 }] : [], unreadMessages: 0 }
  if (url === '/applications' && method === 'POST') {
    if (role !== 'STUDENT') throw new DemoError(403, 'FORBIDDEN', '请使用学生演示账号报名')
    if (applicationStatus) throw new DemoError(400, 'INVALID_ARGUMENT', '该班次已报名')
    applicationStatus = 'PENDING'
    return [{ key: shift.shiftId, code: 'OK', message: '报名已提交', data: application() }]
  }
  if (url === '/me/shifts') return page(applicationStatus ? [myShift()] : [])
  if (url === '/me/shifts/demo-shift') return myShift()
  if (url === '/employer/shifts' || url === '/employer/dashboard/shifts') return page([shift])
  if (url === '/employer/shifts/demo-shift/roster') return { shift, roster: page(applicationStatus === 'HIRED' ? [assignment()] : []) }
  if (url === '/employer/shifts/demo-shift/applications') return page(applicationStatus ? [application()] : [])
  if (url === '/applications/demo-application/approve' && method === 'POST') {
    if (role !== 'EMPLOYER') throw new DemoError(403, 'FORBIDDEN', '请使用用工方演示账号审核')
    if (input.decision !== 'HIRE') throw new DemoError(501, 'DEMO_UNAVAILABLE', '本地演示目前支持录用操作')
    applicationStatus = 'HIRED'
    return { application: application(), assignment: assignment(), warnings: [] }
  }
  if (url === '/check-ins/matches' && method === 'POST') {
    if (role !== 'STUDENT' || applicationStatus !== 'HIRED') return { candidates: [], requiresSelection: false }
    return { candidates: [{ assignmentId: 'demo-assignment', shiftId: shift.shiftId,
      postTitle: post.title, startAt: shift.startAt, endAt: shift.endAt, locationName: location.name }], requiresSelection: false }
  }
  if (url === '/check-ins' && method === 'POST') {
    if (role !== 'STUDENT' || applicationStatus !== 'HIRED') throw new DemoError(403, 'FORBIDDEN', '请先录用演示学生')
    const time = new Date().toISOString()
    if (input.action === 'CHECK_IN') checkInAt ||= time
    else if (input.action === 'CHECK_OUT') {
      if (!checkInAt) throw new DemoError(400, 'INVALID_ARGUMENT', '演示流程请先签到')
      checkOutAt ||= time
    } else throw new DemoError(400, 'INVALID_ARGUMENT', '请选择签到或签退')
    return { action: input.action, recordedAt: input.action === 'CHECK_IN' ? checkInAt : checkOutAt, attendance: attendance() }
  }
  if (url === '/me/attendances') return page(checkInAt ? [attendance()] : [])
  if (url === '/me/attendances/demo-assignment' && checkInAt) return attendance()
  if (url === '/employer/shifts/demo-shift/attendances') return page(checkInAt ? [attendance()] : [])
  if (url === '/me/work-hours' || url === '/employer/work-hours') return page(checkOutAt ? [work()] : [])
  if (url === '/work-hours/demo-work' && checkOutAt) return work()
  if (url === '/work-hours/demo-work/confirm' && method === 'POST' && checkOutAt) {
    if (role !== 'STUDENT' || workStatus !== 'PENDING_STUDENT') throw new DemoError(403, 'FORBIDDEN', '当前不能确认工时')
    workStatus = 'PENDING_UNIT'
    return work()
  }
  if (url === '/work-hours/demo-work/audit' && method === 'POST' && checkOutAt) {
    if (role !== 'EMPLOYER' || workStatus !== 'PENDING_UNIT') throw new DemoError(403, 'FORBIDDEN', '当前不能审核工时')
    workStatus = 'PENDING_CENTER'
    return work()
  }
  if (url === '/me/work-hours/confirmed-summary') return { month, confirmedMinutes: checkOutAt && workStatus !== 'PENDING_STUDENT' ? 180 : 0 }
  if (url === '/ai/answers/demo-answer/feedback' && method === 'POST') return null
  if (url === '/me/qualification') return { applicationId: 'demo-qualification', type: role, status: 'APPROVED',
    submittedAt: date(-24), history: [{ status: 'APPROVED', at: date(-24) }],
    ...(role === 'STUDENT' ? { student: { fullName: '演示学生', studentNo: 'DEMO001', collegeId: 'demo-college', collegeName: '演示学院' } }
      : { employer: { unitName: '校园图书馆', unitTypeCode: 'SCHOOL', contactName: '演示用工方', contactPhone: '', hasProof: false } }) }
  if (url === '/messages' || url === '/me/invitations' || url === '/me/shift-change-requests' ||
      url === '/me/attendances' || url === '/me/work-hours' || url === '/employer/work-hours' ||
      url === '/me/settlements' || url === '/employer/settlements' || url === '/appeals' ||
      url === '/employer/overtime-cases' || url === '/employer/leave-requests' ||
      url === '/employer/shift-change-requests' || url === '/employer/makeup-requests' ||
      url === '/employer/shifts/demo-shift/attendances' || url === '/help/documents') return page([])
  throw new DemoError(501, 'DEMO_UNAVAILABLE', '该功能的本地演示尚未开放')
}
