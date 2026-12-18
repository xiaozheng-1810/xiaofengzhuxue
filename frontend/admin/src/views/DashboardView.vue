<script setup lang="ts">
import { getCenterDashboard, getEmployerDashboard, todoLabels, type EmployerDashboard,
  type Todo } from '@xiaofeng/api/dashboard'
import { timeLabel } from '@xiaofeng/api/recruitment'
import { ElAlert, ElButton } from 'element-plus'
import { onMounted, ref } from 'vue'
import { useSession } from '../session'
import { useRequestFeedback } from '../useRequestFeedback'

const props = defineProps<{ role: 'CENTER' | 'EMPLOYER' }>()
const session = useSession()
const { report } = useRequestFeedback()
const todos = ref<Todo[]>([])
const employer = ref<EmployerDashboard>()
const busy = ref(false)
const error = ref('')

const links: Partial<Record<Todo['type'], string>> = {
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

async function load() {
  busy.value = true
  error.value = ''
  try {
    if (props.role === 'CENTER') todos.value = (await getCenterDashboard()).data.todos
    else {
      employer.value = (await getEmployerDashboard()).data
      todos.value = employer.value.todos
    }
  } catch (failure) {
    todos.value = []
    employer.value = undefined
    error.value = report(failure)
  } finally {
    busy.value = false
  }
}

onMounted(load)
</script>

<template>
  <section>
    <div class="page-heading"><h1>{{ role === 'CENTER' ? '中心审核工作台' : '用工工作台' }}</h1></div>
    <p v-if="busy" role="status">正在读取工作台</p>
    <div v-if="error" class="error-row">
      <ElAlert :title="error" type="error" :closable="false" /><ElButton @click="load">重试</ElButton>
    </div>
    <section v-if="employer" class="content-panel section-panel">
      <h2>今日班次</h2>
      <p>{{ employer.today }} · 空缺 {{ employer.vacancyCount }} 人 · 在招岗位 {{ employer.activePostCount }} 个</p>
      <p v-if="!employer.shifts.length">今天暂无班次</p>
      <ul v-else class="shift-links">
        <li v-for="shift in employer.shifts" :key="shift.shiftId">
          <RouterLink :to="{ path: '/posts', query: { shiftId: shift.shiftId, postId: shift.postId } }">
            {{ timeLabel(shift.startAt) }} 至 {{ timeLabel(shift.endAt) }}
          </RouterLink>
          <RouterLink v-if="session.can('employer.attendance')" :to="{ path: '/attendance', query: { shiftId: shift.shiftId } }">现场考勤</RouterLink>
        </li>
      </ul>
    </section>
    <section v-if="!busy && !error" class="section-panel">
      <h2>待办事项</h2>
      <div class="todo-grid">
        <RouterLink v-for="todo in todos" :key="todo.type" class="content-panel todo"
          :to="links[todo.type] || '/'">
          <span>{{ todoLabels[todo.type] }}</span><strong>{{ todo.count }}</strong>
        </RouterLink>
        <RouterLink v-if="employer" class="content-panel todo" to="/messages?unread=true">
          <span>未读消息</span><strong>{{ employer.unreadMessages }}</strong>
        </RouterLink>
      </div>
    </section>
  </section>
</template>

<style scoped>
.todo-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 200px), 1fr)); gap: 16px; }
.todo { display: flex; justify-content: space-between; align-items: center; gap: 12px; text-decoration: none; }
.todo:hover { background: var(--mint); }
.todo strong { font-size: 24px; font-variant-numeric: tabular-nums; }
.shift-links li { margin: 6px 0; }
.shift-links a + a { margin-left: 18px; }
</style>
