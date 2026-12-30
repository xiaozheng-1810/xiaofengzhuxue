import { getCenterDashboard, getEmployerDashboard, todoLabels, type EmployerDashboard, type Todo } from '@xiaofeng/api/dashboard'
import { computed, onMounted, ref } from 'vue'
import { useRequestFeedback } from './useRequestFeedback'

const destinations: Partial<Record<Todo['type'], string>> = {
  STUDENT_QUALIFICATION: '/qualifications?type=STUDENT',
  EMPLOYER_QUALIFICATION: '/qualifications?type=EMPLOYER',
  POST_REVIEW: '/post-reviews',
  WORK_HOURS_REVIEW: '/work-hours?status=PENDING_CENTER',
  SETTLEMENT_APPEAL: '/settlements?appealStatus=PENDING_CENTER#appeals',
  APPLICATION: '/posts?todo=APPLICATION',
  WAITLIST: '/posts?todo=WAITLIST',
  LEAVE_REVIEW: '/posts?todo=LEAVE_REVIEW',
  SHIFT_CHANGE: '/posts?todo=SHIFT_CHANGE',
  MAKEUP_REVIEW: '/attendance?makeupStatus=PENDING#makeups',
  WORK_HOURS_AUDIT: '/work-hours?status=PENDING_UNIT',
  OVERTIME: '/work-hours?overtimeStatus=PENDING#overtime',
  APPEAL_UNIT_REVIEW: '/settlements?appealStatus=PENDING_UNIT#appeals',
}

export function useDashboard(role: 'CENTER' | 'EMPLOYER') {
  const { report } = useRequestFeedback()
  const todos = ref<Todo[]>([])
  const employer = ref<EmployerDashboard>()
  const busy = ref(false)
  const error = ref('')
  const entries = computed(() => todos.value.flatMap(todo => {
    const path = destinations[todo.type]
    return path ? [{ ...todo, path, label: todoLabels[todo.type], icon: path.split('?')[0] }] : []
  }))
  const total = computed(() => entries.value.reduce((sum, item) => sum + item.count, 0))

  async function load() {
    if (busy.value) return
    busy.value = true
    error.value = ''
    try {
      if (role === 'CENTER') todos.value = (await getCenterDashboard()).data.todos
      else {
        employer.value = (await getEmployerDashboard()).data
        todos.value = employer.value.todos
      }
    } catch (failure) {
      todos.value = []
      employer.value = undefined
      error.value = report(failure)
    } finally { busy.value = false }
  }

  onMounted(load)
  return { entries, employer, total, busy, error, load }
}
