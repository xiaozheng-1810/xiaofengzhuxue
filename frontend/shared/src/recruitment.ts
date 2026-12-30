import { request, type DictionaryItem, type Page } from './index'

export interface Location {
  locationId: string
  name: string
  address: string
}

export interface LocationItem extends DictionaryItem { address: string }
export interface Subsidy {
  amount: string
  condition: 'FULL_SHIFT' | 'HAS_APPROVED_MINUTES' | 'MIN_APPROVED_MINUTES'
  thresholdMinutes?: number
}
export interface PostDraft {
  title: string
  categoryId: string
  description: string
  eligibility?: string
  locationId: string
  hourlyRate: string
  subsidy: Subsidy | null
}
interface DraftFields extends Omit<PostDraft, 'subsidy'> {
  amount: string
  condition: Subsidy['condition']
  thresholdMinutes?: string | number
}

function positiveMoney(value: string) {
  const trimmed = value.trim()
  if (!/^\d{1,10}(\.\d{1,2})?$/.test(trimmed) || !/[1-9]/.test(trimmed)) return ''
  const [whole, fraction = ''] = trimmed.split('.')
  return whole + '.' + fraction.padEnd(2, '0')
}

export function preparePostDraft(fields: DraftFields) {
  const issues: Partial<Record<keyof DraftFields, string>> = {}
  const hourlyRate = positiveMoney(fields.hourlyRate)
  const amount = positiveMoney(fields.amount)
  const threshold = fields.condition === 'MIN_APPROVED_MINUTES' ? fields.thresholdMinutes : undefined
  if (!fields.title.trim()) issues.title = '请填写岗位名称'
  if (!fields.categoryId) issues.categoryId = '请选择岗位类别'
  if (!fields.locationId) issues.locationId = '请选择工作地点'
  if (!fields.description.trim()) issues.description = '请填写工作内容'
  if (!hourlyRate) issues.hourlyRate = '时薪须大于零，最多两位小数'
  if (fields.amount.trim()) {
    if (!amount) issues.amount = '补贴须大于零，最多两位小数'
    if (fields.condition === 'MIN_APPROVED_MINUTES' && !/^[1-9]\d*$/.test(String(threshold))) {
      issues.thresholdMinutes = '请填写大于零的整数分钟'
    }
  }
  const draft: PostDraft | undefined = Object.keys(issues).length ? undefined : {
    title: fields.title.trim(), categoryId: fields.categoryId, locationId: fields.locationId,
    description: fields.description.trim(), eligibility: fields.eligibility?.trim(), hourlyRate,
    subsidy: amount ? { amount, condition: fields.condition,
      thresholdMinutes: threshold == null ? undefined : Number(threshold) } : null,
  }
  return { issues, draft }
}

export interface Post {
  postId: string
  postNo: string
  unitId: string
  status: 'DRAFT' | 'PENDING_REVIEW' | 'RETURNED' | 'PUBLISHED' | 'UNPUBLISHED'
  draft: PostDraft
  approvedTerms?: { version: number; locationId: string; hourlyRate: string; subsidy?: Subsidy }
  currentReviewId?: string
  hardshipPriority: boolean
}
export interface ShiftInput {
  startAt: string
  endAt: string
  applicationDeadlineAt: string
  capacity: number
}
export interface Shift extends ShiftInput {
  shiftId: string
  postId: string
  remainingSeats: number
  status: 'OPEN' | 'CANCELLED' | 'ENDED'
  admission: 'APPLY' | 'WAITLIST' | 'CLOSED'
  cancelReason?: string
}
export interface PublicPost {
  postId: string
  postNo: string
  title: string
  categoryId: string
  description: string
  eligibility?: string
  unitName: string
  location: Location
  hourlyRate: string
  subsidy?: Subsidy
  hardshipPriority: boolean
  shifts: Shift[]
}
export interface PostReview {
  reviewId: string
  postId: string
  unitId: string
  type: 'INITIAL' | 'TERMS_CHANGE'
  proposed: PostDraft
  status: 'PENDING' | 'APPROVED' | 'RETURNED'
  hardshipPriority?: boolean
  reason?: string
  submittedAt: string
  reviewedAt?: string
}
export interface Application {
  applicationId: string
  shiftId: string
  postId: string
  kind: 'REGULAR' | 'WAITLIST' | 'TRANSFER'
  status: 'PENDING' | 'WAITLISTED' | 'HIRED' | 'REJECTED' | 'WITHDRAWN' | 'CLOSED'
  note?: string
  reason?: string
  hasTimeConflict: boolean
  submittedAt: string
  student?: { studentId: string; displayName: string; studentNoMasked?: string; hardshipPriorityEligible?: boolean }
}
export interface Assignment {
  assignmentId: string
  applicationId: string
  shiftId: string
  studentId: string
  displayName?: string
  status: 'ACTIVE' | 'LEAVE_APPROVED' | 'MOVED' | 'CANCELLED' | 'COMPLETED'
  termsVersion: number
  locationId: string
  hourlyRate: string
  subsidy?: Subsidy
}
export interface Warning {
  code: 'PROJECTED_MONTH_LIMIT_EXCEEDED'
  month: string
  limitMinutes: number
  projectedMinutes: number
}
export interface Invitation {
  invitationId: string
  applicationId: string
  shiftId: string
  status: 'PENDING' | 'ACCEPTED' | 'DECLINED' | 'EXPIRED' | 'CLOSED'
  expiresAt: string
  respondedAt?: string
}
export interface LeaveRequest {
  requestId: string
  assignmentId: string
  shiftId: string
  reason: string
  status: 'PENDING' | 'APPROVED' | 'REJECTED' | 'CLOSED'
  reviewReason?: string
  submittedAt: string
  reviewedAt?: string
}
export interface ShiftChange {
  requestId: string
  assignmentId: string
  fromShift: Shift
  toShift: Shift
  reason?: string
  status: 'PENDING' | 'ACCEPTED' | 'DECLINED' | 'EXPIRED' | 'CLOSED'
  submittedAt: string
  expiresAt: string
  respondedAt?: string
}
export interface MyShift {
  postTitle: string
  location: Location
  application: Application
  shift: Shift
  assignment?: Assignment
  invitations: Invitation[]
  leaveRequests: LeaveRequest[]
  shiftChangeRequests: ShiftChange[]
}
export interface BatchItem<T> { key: string; code: string; message: string; data: T | null }

export interface Rate { code: string; label: string; hourlyRate: string }
export interface BusinessRules {
  month: string
  monthlyHourLimit: { limitMinutes: number; effectiveMonth: string } | null
  nextMonthlyHourLimit?: { limitMinutes: number; effectiveMonth: string }
  hourlyRateTiers: Rate[]
  defaultAppealPeriodDays: number
}

const employerPosts = '/employer/posts'
const employerShifts = '/employer/shifts'
const locations = '/admin/dictionaries/locations'

export function queryPath(path: string, filters: Record<string, string | number | boolean | undefined> = {}) {
  const query: string[] = []
  for (const [field, value] of Object.entries(filters)) {
    if (value !== undefined && value !== '') query.push(encodeURIComponent(field) + '=' + encodeURIComponent(String(value)))
  }
  const encoded = query.join('&')
  return encoded ? path + '?' + encoded : path
}

export function getEmployerPosts(filters: {page?: number; keyword?: string; status?: string} = {}) {
  return request<Page<Post>>(queryPath(employerPosts, filters))
}
export function getEmployerPost(id: string) { return request<Post>(employerPosts + '/' + encodeURIComponent(id)) }
export function getCategories() { return request<DictionaryItem[]>('/dictionaries/post-categories') }
export function adminDictionary(type: 'post-categories' | 'unit-types', filters = {}) {
  return request<Page<DictionaryItem>>(queryPath('/admin/dictionaries/' + type, filters))
}
export function addDictionary(type: 'post-categories' | 'unit-types', input: { code: string; name: string }) {
  return request<DictionaryItem>('/admin/dictionaries/' + type, { method: 'POST', json: input })
}
export function updateDictionary(type: 'post-categories' | 'unit-types', id: string, input: { name?: string; active?: boolean }) {
  return request<DictionaryItem>('/admin/dictionaries/' + type + '/' + encodeURIComponent(id), { method: 'PATCH', json: input })
}
export function getLocations(filters: { keyword?: string; page?: number; pageSize?: number } = {}) {
  return request<Page<Location>>(queryPath('/employer/locations', filters))
}
export function adminLocations(filters: { keyword?: string; page?: number } = {}) {
  return request<Page<LocationItem>>(queryPath(locations, filters))
}
export function addLocation(input: { code: string; name: string; address: string }) {
  return request<LocationItem>(locations, { method: 'POST', json: input })
}
export function updateLocation(id: string, input: { name?: string; address?: string; active?: boolean }) {
  return request<LocationItem>(locations + '/' + encodeURIComponent(id), { method: 'PATCH', json: input })
}
export function getRules(month?: string) { return request<BusinessRules>(queryPath('/business-rules', { month })) }
export function saveLimit(limitMinutes: number) {
  return request<BusinessRules>('/business-rules/monthly-hour-limit', { method: 'PUT', json: { limitMinutes } })
}
export function saveRates(rates: Rate[]) {
  return request<BusinessRules>('/business-rules/hourly-rate-tiers', { method: 'PUT', json: { rates } })
}
export function saveAppealPeriod(days: number) {
  return request<BusinessRules>('/business-rules/default-appeal-period', { method: 'PUT', json: { days } })
}

export function createPost(input: PostDraft) { return request<Post>(employerPosts, { method: 'POST', json: input }) }
export function updatePost(id: string, input: PostDraft) {
  return request<Post>(employerPosts + '/' + encodeURIComponent(id), { method: 'PATCH', json: input })
}
export function submitPost(id: string) { return request<PostReview>('/posts/' + encodeURIComponent(id) + '/submit', { method: 'POST' }) }
export function setPublication(id: string, publish: boolean) {
  return request<Post>(employerPosts + '/' + encodeURIComponent(id) + (publish ? '/republish' : '/unpublish'), { method: 'POST' })
}
export function addShifts(id: string, shifts: ShiftInput[]) {
  return request<Shift[]>(employerPosts + '/' + encodeURIComponent(id) + '/shifts/batch-create', { method: 'POST', json: { shifts } })
}
export function getEmployerShifts(filters: {postId?: string; page?: number; pageSize?: number; status?: string} = {}) {
  return request<Page<Shift>>(queryPath(employerShifts, filters))
}
export function getRoster(shiftId: string) {
  return request<{shift: Shift; roster: Page<Assignment>}>(employerShifts + '/' + encodeURIComponent(shiftId) + '/roster')
}
export function cancelShift(shiftId: string, reason: string) {
  return request<Shift>(employerShifts + '/' + encodeURIComponent(shiftId) + '/cancel', { method: 'POST', json: { reason } })
}
export function getPostReviews(filters: {status?: string; page?: number} = {}) {
  return request<Page<PostReview>>(queryPath('/post-reviews', filters))
}
export function getPostReview(id: string) { return request<PostReview>('/post-reviews/' + encodeURIComponent(id)) }
export function decidePost(id: string, input: { decision: 'APPROVE' | 'RETURN'; reason?: string; hardshipPriority?: boolean }) {
  return request<PostReview>('/post-reviews/' + encodeURIComponent(id) + '/decision', { method: 'POST', json: input })
}
export function getPublicPosts(filters: { page?: number; postNo?: string; keyword?: string; categoryId?: string; locationId?: string; from?: string; to?: string } = {}) {
  return request<Page<PublicPost>>(queryPath('/posts', filters))
}
export function getPublicLocations() { return request<Location[]>('/posts/locations') }
export function getPublicPost(id: string) { return request<PublicPost>('/posts/' + encodeURIComponent(id)) }
export function applyToShifts(postId: string, shiftIds: string[], note?: string) {
  return request<BatchItem<Application>[]>('/applications', { method: 'POST', json: { postId, shiftIds, note } })
}
export function joinWaitlist(shiftId: string, note?: string) {
  return request<Application>('/shifts/' + encodeURIComponent(shiftId) + '/waitlist', { method: 'POST', json: { note } })
}
export function listApplications(shiftId: string, filters: { status?: string; keyword?: string; page?: number } = {}) {
  return request<Page<Application>>(queryPath(employerShifts + '/' + encodeURIComponent(shiftId) + '/applications', filters))
}
export function decideApplication(id: string, decision: 'HIRE' | 'REJECT', reason?: string) {
  return request<{ application: Application; assignment?: Assignment; warnings: Warning[] }>(
    '/applications/' + encodeURIComponent(id) + '/approve', { method: 'POST', json: { decision, reason } },
  )
}
export function sendInvitations(shiftId: string, applicationIds: string[]) {
  return request<BatchItem<Invitation>[]>(employerShifts + '/' + encodeURIComponent(shiftId) + '/invitations',
    { method: 'POST', json: { applicationIds } })
}
export function withdrawApplication(id: string) {
  return request<Application>('/applications/' + encodeURIComponent(id) + '/withdraw', { method: 'POST' })
}
export function getMyShifts(filters: {view?: 'APPLYING' | 'ASSIGNED' | 'ENDED'; from?:string; to?:string; page?: number; pageSize?: number} = {}) {
  return request<Page<MyShift>>(queryPath('/me/shifts', filters))
}
export function getMyShift(shiftId: string, applicationId?: string) {
  return request<MyShift>(queryPath('/me/shifts/' + encodeURIComponent(shiftId), { applicationId }))
}
export function respondInvitation(id: string, decision: 'ACCEPT' | 'DECLINE') {
  return request<{invitation: Invitation; assignment?: Assignment; warnings: Warning[]}>(
    '/invitations/' + encodeURIComponent(id) + '/respond', { method: 'POST', json: { decision } },
  )
}
export function submitLeave(id: string, reason: string) {
  return request<LeaveRequest>('/me/assignments/' + encodeURIComponent(id) + '/leave-requests', { method: 'POST', json: { reason } })
}
export function listLeaves(filters: {shiftId?: string; status?: string; page?: number} = {}) {
  return request<Page<LeaveRequest>>(queryPath('/employer/leave-requests', filters))
}
export function listShiftChanges(filters: { shiftId?: string; status?: string; page?: number } = {}) {
  return request<Page<ShiftChange>>(queryPath('/employer/shift-change-requests', filters))
}
export const shiftChangeLabels: Record<ShiftChange['status'], string> = {
  PENDING: '待答复', ACCEPTED: '已接受', DECLINED: '已拒绝', EXPIRED: '已过期', CLOSED: '已关闭',
}
export function decideLeave(id: string, decision: 'APPROVE' | 'REJECT', reason?: string) {
  return request<LeaveRequest>('/employer/leave-requests/' + encodeURIComponent(id) + '/review', { method: 'POST', json: { decision, reason } })
}
export function proposeShiftChange(id: string, targetShiftId: string, reason?: string) {
  return request<ShiftChange>('/employer/assignments/' + encodeURIComponent(id) + '/shift-change-requests',
    { method: 'POST', json: { targetShiftId, reason } })
}
export function respondShiftChange(id: string, decision: 'ACCEPT' | 'DECLINE') {
  return request<{request: ShiftChange; assignment?: Assignment; warnings: Warning[]}>(
    '/shift-change-requests/' + encodeURIComponent(id) + '/respond', { method: 'POST', json: { decision } },
  )
}
export function chinaTime(input: string) { return input ? input + (input.length === 16 ? ':00' : '') + '+08:00' : '' }
export function beijingInput(value: string) {
  const timestamp = Date.parse(value)
  if (Number.isNaN(timestamp)) return ''
  return new Date(timestamp + 8 * 3600000).toISOString().slice(0, -1)
}
export function timeLabel(value: string) { return (beijingInput(value) || value).slice(0, 16).replace('T', ' ') }

export function shiftPeriod(start: string, end: string) {
  const from = timeLabel(start)
  const to = timeLabel(end)
  return from.slice(0, 10) === to.slice(0, 10)
    ? from + ' – ' + to.slice(11)
    : from + ' 至 ' + to
}
