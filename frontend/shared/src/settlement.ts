import { downloadResource, request, type Page } from './index'
import { queryPath, type BatchItem } from './recruitment'

export interface SettlementLine {
  lineId: string
  unitId: string
  postId: string
  postTitle: string
  hourlyRate: string
  payableMinutes: number
  wages: string
  subsidyAmount: string
  amount: string
}
export interface Totals { payableMinutes: number; wages: string; subsidyAmount: string; amount: string }
export interface Target { kind: 'STATEMENT' | 'SUPPLEMENT'; id: string }
export interface Publication extends Target { publicationId: string; publishedAt: string; appealDeadlineAt: string }
export type Status = 'DRAFT' | 'PUBLISHED' | 'FINALIZED'
export interface Supplement {
  supplementId: string
  statementId: string
  status: Status
  reason: string
  lines: SettlementLine[]
  totals: Totals
  publication?: Publication
  finalizedAt?: string
}
export interface Adjustment {
  adjustmentId: string
  appealId: string
  lineId: string
  reason: string
  operatorId: string
  adjustedAt: string
  deltaAmount: string
  before: SettlementLine
  after: SettlementLine
}
export interface Settlement {
  statementId: string
  studentId: string
  month: string
  status: Status
  lines: SettlementLine[]
  totals: Totals
  publication?: Publication
  supplements: Supplement[]
  adjustments: Adjustment[]
  finalizedAt?: string
}
export interface Appeal {
  appealId: string
  statementId: string
  publicationId: string
  lineId: string
  unitId: string
  reason: string
  status: 'PENDING_UNIT' | 'PENDING_CENTER' | 'DECIDED'
  submittedAt: string
  unitOpinion?: string
  decision?: 'UPHOLD' | 'ADJUST'
  decisionReason?: string
  decidedAt?: string
  adjustment?: Adjustment
}
export const settlementLabels: Record<Status, string> = { DRAFT:'待公示', PUBLISHED:'已公示', FINALIZED:'已定稿' }
export const appealLabels: Record<Appeal['status'], string> = { PENDING_UNIT:'待单位核实', PENDING_CENTER:'待中心裁定', DECIDED:'已裁定' }
export interface Deferred { reasons: string[] }

const part = encodeURIComponent

export function getSettlements(role:'me'|'employer'|'center',filters:{month?:string;status?:string;studentId?:string;unitId?:string;page?:number} = {}) {
  return request<Page<Settlement>>(queryPath('/'+role+'/settlements',filters))
}
export function getStatement(id:string) { return request<Settlement>('/settlement-statements/'+part(id)) }
export function generateStatements(month:string,studentIds:string[]) {
  return request<BatchItem<Settlement|Deferred>[]>('/settlements/'+part(month)+'/generate',{method:'POST',json:{studentIds}})
}
export function addSupplement(id:string,workHourRevisionIds:string[],reason:string) {
  return request<Supplement>('/center/settlements/'+part(id)+'/supplements',{method:'POST',json:{workHourRevisionIds,reason}})
}
export function publishStatements(month:string,targets:Target[],appealPeriodDays?:number) {
  return request<BatchItem<Publication|Deferred>[]>('/settlements/'+part(month)+'/publish',{method:'POST',json:{targets,appealPeriodDays}})
}
export function finalizeStatements(month:string,targets:Target[]) {
  return request<BatchItem<Target & {status:Status;finalizedAt:string}>[]>('/settlements/'+part(month)+'/finalize',{method:'POST',json:{targets}})
}
export function downloadSettlement(month:string,unitId?:string) {
  return downloadResource(queryPath('/settlements/'+part(month)+'/export',{unitId}),'定稿清单-'+month+'.xlsx')
}

export type ReportType = 'student-work-hours' | 'unit-employment' | 'remuneration'
export interface ReportFilters { month: string; unitId: string; postId: string; studentId: string }
export interface ReportTotals {
  hiredCount: number
  verifiedMinutes: number
  payableMinutes: number
  wages: string
  subsidyAmount: string
  amount: string
}
export interface ReportRow extends Partial<ReportTotals> {
  unitId: string
  unitName: string
  postId: string
  postTitle: string
  studentId?: string
  studentName?: string
  shiftId?: string
  startAt?: string
  endAt?: string
}
export interface Report { month: string; summary: ReportTotals; rows: Page<ReportRow> }
export const reportLabels: Record<ReportType, string> = {
  'student-work-hours': '学生工时台账',
  'unit-employment': '单位用工统计',
  remuneration: '酬金支出报表',
}
export function getReport(type: ReportType, filters: ReportFilters, page: number) {
  return request<Report>(queryPath('/reports/' + type, { ...filters, page }))
}
export function downloadReport(type: ReportType, filters: ReportFilters) {
  return downloadResource(queryPath('/reports/' + type + '/export', { ...filters }), reportLabels[type] + '.xlsx')
}
export function getAppeals(filters:{month?:string;status?:string;statementId?:string;page?:number} = {}) {
  return request<Page<Appeal>>(queryPath('/appeals',filters))
}
export function getAppeal(id: string) { return request<Appeal>('/appeals/' + part(id)) }
export function sendAppeal(publicationId:string,lineId:string,reason:string) {
  return request<Appeal>('/appeals',{method:'POST',json:{publicationId,lineId,reason}})
}
export function unitReviewAppeal(id:string,opinion:string) {
  return request<Appeal>('/appeals/'+part(id)+'/unit-review',{method:'POST',json:{opinion}})
}
export function decideAppeal(id:string,input:{decision:'UPHOLD'|'ADJUST';reason:string;workHourRevisionIds?:string[]}) {
  return request<Appeal>('/appeals/'+part(id)+'/decision',{method:'POST',json:input})
}
export function businessMonth() {
  const parts = new Intl.DateTimeFormat('en-CA',{timeZone:'Asia/Shanghai',year:'numeric',month:'2-digit'})
    .formatToParts(new Date())
  return parts.find(part => part.type === 'year')!.value + '-' + parts.find(part => part.type === 'month')!.value
}
