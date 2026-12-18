import { request, type Page } from './index'
import { listMakeups } from './attendance'
import { listApplications, listLeaves, listShiftChanges, queryPath, type Invitation, type MyShift, type Shift, type ShiftChange } from './recruitment'

export const todoLabels = {
  WAITLIST_INVITATION: '待答复候补邀请',
  SHIFT_CHANGE: '待答复调班',
  WORK_HOURS_CONFIRM: '待确认工时',
  APPLICATION: '待筛选报名',
  WAITLIST: '候补报名',
  LEAVE_REVIEW: '待审批请假',
  MAKEUP_REVIEW: '待核实补卡',
  WORK_HOURS_AUDIT: '待审核工时',
  OVERTIME: '待裁定超额工时',
  APPEAL_UNIT_REVIEW: '待核实结算申诉',
  STUDENT_QUALIFICATION: '待审核在校认证',
  EMPLOYER_QUALIFICATION: '待审核单位入驻',
  POST_REVIEW: '待审核岗位',
  WORK_HOURS_REVIEW: '待中心复核工时',
  SETTLEMENT_APPEAL: '待裁定结算申诉',
}

export interface Todo { type: keyof typeof todoLabels; count: number }
export interface CenterDashboard { todos: Todo[] }
export interface StudentDashboard extends CenterDashboard {
  today: string
  shifts: MyShift[]
  unreadMessages: number
}
export interface EmployerDashboard extends CenterDashboard {
  today: string
  shifts: Shift[]
  vacancyCount: number
  activePostCount: number
  unreadMessages: number
}

export const getStudentDashboard = () => request<StudentDashboard>('/me/dashboard')
export const getEmployerDashboard = () => request<EmployerDashboard>('/employer/dashboard')
export const getCenterDashboard = () => request<CenterDashboard>('/center/dashboard')

const shiftTodos = ['APPLICATION', 'WAITLIST', 'LEAVE_REVIEW', 'SHIFT_CHANGE', 'MAKEUP_REVIEW'] as const
export type ShiftTodo = typeof shiftTodos[number]
export const shiftTodo = (value: unknown) => shiftTodos.find(item => item === value)
export const getTodoShifts = (todo: ShiftTodo, page: number) =>
  request<Page<Shift>>(queryPath('/employer/dashboard/shifts', { todo, page }))
export const getPendingInvitations = (page: number) =>
  request<Page<Invitation>>(queryPath('/me/invitations', { status: 'PENDING', page }))
export const getPendingChanges = (page: number) =>
  request<Page<ShiftChange>>(queryPath('/me/shift-change-requests', { status: 'PENDING', page }))

export async function getShiftTodoItems(todo: ShiftTodo, shiftId: string, page: number) {
  const pending = { shiftId, page, status: 'PENDING' }
  switch (todo) {
    case 'LEAVE_REVIEW': return { kind: todo, ...(await listLeaves(pending)).data } as const
    case 'SHIFT_CHANGE': return { kind: todo, ...(await listShiftChanges(pending)).data } as const
    case 'MAKEUP_REVIEW': return { kind: todo, ...(await listMakeups(pending)).data } as const
    default: return { kind: todo, ...(await listApplications(shiftId, {
      page, status: todo === 'APPLICATION' ? 'PENDING' : 'WAITLISTED',
    })).data } as const
  }
}
