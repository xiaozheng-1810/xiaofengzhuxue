import type { Message } from '@xiaofeng/api'
import type { RouteLocationRaw } from 'vue-router'
import { useSession } from './session'

export function useMessageRoute() {
  const session = useSession()
  return function route(target: NonNullable<Message['target']>): RouteLocationRaw | undefined {
    if (target.type === 'QUALIFICATION' && session.canVisit('employer.qualification')) return '/qualification'
    if (target.type === 'ATTENDANCE' && target.shiftId && session.canVisit('employer.attendance')) {
      return { path: '/attendance', query: { shiftId: target.shiftId } }
    }
    if (target.type === 'WORK_HOURS' && session.canVisit('employer.work-hours')) {
      return { path: '/work-hours', query: { workHoursId: target.id } }
    }
    if (session.canVisit('employer.settlement')) {
      if (target.type === 'SETTLEMENT') return { path: '/settlements', query: { statementId: target.id } }
      if (target.type === 'APPEAL') return { path: '/settlements', query: { appealId: target.id } }
    }
    if (session.canVisit('employer.recruitment')) {
      if (target.type === 'POST') return { path: '/posts', query: { postId: target.id } }
      if (target.shiftId && ['APPLICATION', 'INVITATION', 'LEAVE_REQUEST', 'SHIFT_CHANGE'].includes(target.type)) {
        return { path: '/posts', query: { shiftId: target.shiftId } }
      }
    }
    return undefined
  }
}
