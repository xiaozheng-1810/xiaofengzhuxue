import { request, type Page } from './index'
import { queryPath, type BatchItem } from './recruitment'

export type Action = 'CHECK_IN' | 'CHECK_OUT'
export interface Candidate { assignmentId: string; shiftId: string; postTitle: string; startAt: string; endAt: string; locationName: string }
export interface Makeup {
  makeupId: string
  assignmentId: string
  action: Action
  occurredAt: string
  reason: string
  status: 'PENDING' | 'APPROVED' | 'REJECTED'
  submittedAt: string
  reviewedAt?: string
  reviewReason?: string
}
export interface Attendance {
  assignmentId: string
  shiftId: string
  studentId: string
  displayName?: string
  startAt: string
  endAt: string
  checkInAt?: string
  checkOutAt?: string
  effectiveCheckInAt?: string
  effectiveCheckOutAt?: string
  makeupDeadlineAt: string
  status: 'PENDING' | 'PARTIAL' | 'NEEDS_REVIEW' | 'VERIFIED' | 'NO_SHOW' | 'VOID'
  flags: string[]
  checkInLocationStatus?: LocationStatus
  checkOutLocationStatus?: LocationStatus
  locationReview?: { reviewedAt:string; opinion:string }
  makeupRequests: Makeup[]
}
export interface TimeInterval { startAt: string; endAt: string }
export interface Extra extends TimeInterval {
  extraId: string
  reason: string
  employerDecision?: 'APPROVE' | 'REJECT'
  centerDecision?: 'APPROVE' | 'REJECT'
  approvedIntervals?: TimeInterval[]
}
export interface ExtraReview {
  extraId: string
  decision: 'APPROVE' | 'REJECT'
  approvedIntervals?: TimeInterval[]
  reason?: string
}
export interface Dispute {
  disputeId: string
  reason: string
  status: 'OPEN' | 'RESOLVED'
  submittedAt: string
  opinion?: string
  resolvedAt?: string
}
export interface WorkHours {
  workHoursId: string
  revisionId: string
  assignmentId: string
  shiftId: string
  studentId: string
  unitId: string
  month: string
  status: 'PENDING_STUDENT' | 'PENDING_UNIT' | 'PENDING_CENTER' | 'DISPUTED' | 'OVERTIME_PENDING' | 'LOCKED'
  inShiftMinutes: number
  extraMinutes: number
  confirmedMinutes: number
  verifiedMinutes?: number
  finalPayableMinutes?: number
  lockType?: 'NORMAL' | 'OVERTIME'
  extras: Extra[]
  dispute?: Dispute
  history: { action: string; at: string; operatorId: string; conclusion: string; reason?: string }[]
}
export interface OvertimeInput { workHoursId: string; payableMinutes: number; approvedOverLimitMinutes: number; basis?: string }
export interface OvertimeCase {
  caseId: string
  studentId: string
  unitId: string
  month: string
  limitMinutes: number
  status: 'PENDING' | 'SUBMITTED'
  items: {workHoursId: string; shiftId: string; verifiedMinutes: number; payableMinutes?: number; approvedOverLimitMinutes?: number; basis?: string}[]
}

export const attendanceLabels: Record<string, string> = {
  PENDING:'待打卡', PARTIAL:'部分打卡', NEEDS_REVIEW:'考勤待核实', VERIFIED:'已核实', NO_SHOW:'未到岗', VOID:'已作废',
  LOCATION_ABNORMAL:'定位异常', CHECK_IN_LOCATION_ABNORMAL:'签到定位异常', CHECK_OUT_LOCATION_ABNORMAL:'签退定位异常',
  LATE:'迟到', EARLY_LEAVE:'早退', MISSING_IN:'缺签到', MISSING_OUT:'缺签退',
}
export const workLabels: Record<string, string> = {
  PENDING_STUDENT:'待学生确认', PENDING_UNIT:'待单位审核', PENDING_CENTER:'待中心复核',
  DISPUTED:'异议处理中', OVERTIME_PENDING:'待超额裁定', LOCKED:'已锁定',
}

const part = encodeURIComponent

export type LocationStatus = 'LOCATED' | 'DENIED' | 'TIMEOUT' | 'UNAVAILABLE'
export function punchAtAssignment(id: string, input: {action: Action; locationStatus: LocationStatus; requestId: string}) {
  return request<{attendance: Attendance; action: Action; recordedAt: string}>(
    '/me/assignments/' + part(id) + '/punches', {method:'POST',json:input})
}
export function locationIssues(item:Attendance):string {
  const label=(status?:LocationStatus) => status==='DENIED'?'未授权':status==='TIMEOUT'?'定位超时':status==='UNAVAILABLE'?'定位不可用':''
  const input=label(item.checkInLocationStatus)
  const output=label(item.checkOutLocationStatus)
  const details=[input?'签到 · '+input:'',output?'签退 · '+output:''].filter(Boolean)
  return details.join('，') || item.flags.filter(key=>key.includes('LOCATION')).map(key=>attendanceLabels[key]||'定位异常').join('，')
}

export function reviewLocation(assignmentId:string,opinion:string){
  return request<Attendance>('/employer/assignments/'+part(assignmentId)+'/attendance/location-review',
    {method:'POST',json:{opinion}})
}
export function myAttendance(page = 1) { return request<Page<Attendance>>(queryPath('/me/attendances',{page})) }
export function myAttendanceDetail(id: string) { return request<Attendance>('/me/attendances/' + part(id)) }
export function shiftAttendance(id: string, filters: {page?: number; pageSize?: number; status?: string; flag?: string} = {}) {
  return request<Page<Attendance>>(queryPath('/employer/shifts/'+part(id)+'/attendances', filters))
}
export function addMakeup(id: string, input: {action: Action; occurredAt: string; reason: string}) {
  return request<Makeup>('/me/assignments/'+part(id)+'/makeup-requests',{method:'POST',json:input})
}
export function listMakeups(filters: {page?: number; shiftId?: string; status?: string} = {}) {
  return request<Page<Makeup>>(queryPath('/employer/makeup-requests', filters))
}
export function reviewMakeup(id: string, decision: 'APPROVE' | 'REJECT', reason?: string) {
  return request<{request:Makeup;attendance:Attendance}>('/employer/makeup-requests/'+part(id)+'/review',{method:'POST',json:{decision,reason}})
}
export function markNoShow(id: string, reason: string) {
  return request<Attendance>('/employer/assignments/'+part(id)+'/attendance/no-show',{method:'POST',json:{reason}})
}
export function getWork(role: 'me' | 'employer' | 'center', filters: {page?:number;pageSize?:number;month?:string;unitId?:string;shiftId?:string;status?:string} = {}) {
  return request<Page<WorkHours>>(queryPath('/'+role+'/work-hours',filters))
}

export function getConfirmedWorkSummary(month?: string) {
  const query = month ? '?month=' + encodeURIComponent(month) : ''
  return request<{ month: string; confirmedMinutes: number }>('/me/work-hours/confirmed-summary' + query)
}
export function workDetail(id: string, revisionId?: string) {
  return request<WorkHours>(queryPath('/work-hours/'+part(id),{revisionId}))
}
export function confirmWork(id: string) {
  return request<WorkHours>('/work-hours/'+part(id)+'/confirm',{method:'POST'})
}
export function addExtraWork(id: string, input: TimeInterval & {reason:string}) {
  return request<Extra>('/work-hours/'+part(id)+'/extra-requests',{method:'POST',json:input})
}
export function addDispute(id: string, reason: string) {
  return request<Dispute>('/work-hours/'+part(id)+'/disputes',{method:'POST',json:{reason}})
}
export function resolveDispute(id:string, disputeId:string, input:{opinion:string;correctedIntervals?:TimeInterval[]}) {
  return request<WorkHours>('/work-hours/'+part(id)+'/disputes/'+part(disputeId)+'/resolve',{method:'POST',json:input})
}
export function auditWork(id:string, extraReviews:ExtraReview[], opinion?:string) {
  return request<WorkHours>('/work-hours/'+part(id)+'/audit',{method:'POST',json:{extraReviews,opinion}})
}
export function reviewWork(input:{month:string;unitId:string;items:{workHoursId:string;decision:'LOCK'|'RETURN';reason?:string;extraReviews:ExtraReview[]}[]}) {
  return request<BatchItem<WorkHours>[]>('/center/work-hours/batch-review',{method:'POST',json:input})
}
export function correctWork(id:string, correctedIntervals:TimeInterval[],reason:string) {
  return request<WorkHours>('/center/work-hours/'+part(id)+'/correction-revisions',{method:'POST',json:{correctedIntervals,reason}})
}
export function getOvertime(role:'employer'|'center', filters:{month?:string; unitId?:string; status?:string;page?:number} = {}) {
  return request<Page<OvertimeCase>>(queryPath('/'+role+'/overtime-cases',filters))
}
export function submitOvertime(id:string, items:OvertimeInput[]) {
  return request<OvertimeCase>('/employer/overtime-cases/'+part(id)+'/submit',{method:'POST',json:{items}})
}
