<script setup lang="ts">
import { ApiError, errorMessage } from '@xiaofeng/api'
import { attendanceLabels, listMakeups, markNoShow, reviewMakeup, shiftAttendance,
  type Attendance, type Makeup } from '@xiaofeng/api/attendance'
import { cancelShift, decideApplication, decideLeave, getEmployerShifts, getRoster, listApplications, listLeaves, listShiftChanges,
  proposeShiftChange, sendInvitations, shiftChangeLabels, timeLabel, type Application, type Assignment, type LeaveRequest, type Shift,
  type ShiftChange } from '@xiaofeng/api/recruitment'
import { getShiftTodoItems, getTodoShifts, shiftTodo, todoLabels, type ShiftTodo } from '@xiaofeng/api/dashboard'
import { ref } from 'vue'
import { useH5PageQuery } from '../../components/useH5PageQuery'
import { NativeActionButton, NativeTextInput } from '../../components/nativeControls'

const shifts = ref<Shift[]>([])
const selected = ref<Shift>()
const candidates = ref<Application[]>([])
const roster = ref<Assignment[]>([])
const leaves = ref<LeaveRequest[]>([])
const changes = ref<ShiftChange[]>([])
const attendance = ref<Attendance[]>([])
const makeups = ref<Makeup[]>([])
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const feedback = ref('')
const action = ref<{ type: 'cancel'|'makeup'|'noShow'|'move'; id:string }>()
const reason = ref('')
const destination = ref('')
const focused = ref('')
const todo = ref<ShiftTodo>()
const page = ref(1)
const total = ref(0)
const detailPage = ref(1)
const detailTotal = ref(0)
const labels: Record<string,string> = {
  PENDING:'待处理', WAITLISTED:'候补中', HIRED:'已录用', REJECTED:'已拒绝', WITHDRAWN:'已撤回', CLOSED:'已关闭',
  APPROVED:'已批准', ACTIVE:'有效排班', CANCELLED:'已取消', COMPLETED:'已结束', MOVED:'已调出', LEAVE_APPROVED:'请假已获批',
}
let sequence = 0

function report(failure: unknown) {
  if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') uni.reLaunch({url:'/pages/login/index'})
  else if (failure instanceof ApiError && failure.code === 'QUALIFICATION_REQUIRED') uni.redirectTo({url:'/pages/qualification/index'})
  error.value = errorMessage(failure)
}

async function load() {
  error.value = ''
  loading.value = true
  try {
    const { data } = todo.value ? await getTodoShifts(todo.value, page.value) : await getEmployerShifts({pageSize:100})
    shifts.value = data.items
    total.value = data.total
    if (focused.value) {
      const match = shifts.value.find(item => item.shiftId === focused.value)
        ?? (await getRoster(focused.value)).data.shift
      await open(match)
    }
  }
  catch (failure) { report(failure) }
  finally { loading.value = false }
}

async function open(shift: Shift, requestedPage = 1) {
  detailPage.value = requestedPage
  selected.value = shift
  error.value = ''
  loading.value = true
  const current = ++sequence
  try {
    if (todo.value) {
      const data = await getShiftTodoItems(todo.value, shift.shiftId, requestedPage)
      if (current !== sequence) return
      candidates.value = data.kind === 'APPLICATION' || data.kind === 'WAITLIST' ? data.items : []
      leaves.value = data.kind === 'LEAVE_REVIEW' ? data.items : []
      changes.value = data.kind === 'SHIFT_CHANGE' ? data.items : []
      makeups.value = data.kind === 'MAKEUP_REVIEW' ? data.items : []
      detailTotal.value = data.total
      return
    }
    const [a,r,l,at,makeup,c] = await Promise.all([
      listApplications(shift.shiftId),
      getRoster(shift.shiftId),
      listLeaves({shiftId:shift.shiftId}),
      shiftAttendance(shift.shiftId),
      listMakeups({shiftId:shift.shiftId}),
      listShiftChanges({shiftId:shift.shiftId}),
    ])
    if (current !== sequence) return
    selected.value=r.data.shift; candidates.value=a.data.items; roster.value=r.data.roster.items
    leaves.value=l.data.items; attendance.value=at.data.items; makeups.value=makeup.data.items; changes.value=c.data.items
  } catch (failure) { if (current === sequence) report(failure) }
  finally { if (current === sequence) loading.value = false }
}

async function run(task: () => Promise<string>) {
  if (saving.value) return
  saving.value=true
  error.value=''
  feedback.value=''
  try {
    feedback.value=await task()
    const current = selected.value
    if (todo.value && current) {
      await load()
      selected.value = shifts.value.find(row => row.shiftId === current.shiftId)
    }
    if (selected.value) await open(selected.value)
  } catch (failure) { report(failure) }
  finally { saving.value=false }
}

function confirm(prompt: string, task: () => Promise<string>) {
  uni.showModal({title:'确认操作',content:prompt,success:(value) => { if (value.confirm) void run(task) } })
}

function application(item: Application, decision: 'HIRE'|'REJECT') {
  confirm(decision === 'HIRE' ? '录用这条报名？' : '拒绝这条报名？', async () => {
    const { data } = await decideApplication(item.applicationId,decision)
    if (decision === 'REJECT') return '报名已拒绝'
    return (data.warnings.length ? ['已录用', ...data.warnings.map(w => w.month + ' 预计工时超过月上限')] : ['已录用']).join('。')
  })
}

function invite(item: Application) {
  void run(async () => {
    const result = (await sendInvitations(item.shiftId,[item.applicationId])).data[0]
    return result?.code === 'OK' ? '已发送补位邀请' : result?.message ?? '邀请未发出'
  })
}

function begin(type: 'cancel'|'makeup'|'noShow'|'move', id: string) {
  action.value = {type,id}
  reason.value=''
  destination.value=''
}

function submitReason() {
  const selectedAction=action.value
  if (!selectedAction || !reason.value.trim()) { error.value='请填写事项原因'; return }
  void run(async () => {
    const note=reason.value.trim()
    switch (selectedAction.type) {
      case 'cancel': await cancelShift(selectedAction.id,note); break
      case 'makeup': await reviewMakeup(selectedAction.id,'REJECT',note); break
      case 'noShow': await markNoShow(selectedAction.id,note); break
      case 'move':
        if (!destination.value) return '请选择目标班次'
        await proposeShiftChange(selectedAction.id,destination.value,note); break
    }
    action.value=undefined
    return '事项已处理'
  })
}

useH5PageQuery('/pages/employer-shifts/index', query => {
  todo.value = shiftTodo(query.todo)
  focused.value = todo.value ? '' : query.shiftId ?? ''
  selected.value = undefined
}, load)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header"><h1 class="mobile-title">{{ todo ? todoLabels[todo] : '用工方班次' }}</h1></view>
    <main class="mobile-content">
      <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
      <p v-if="feedback" role="status">{{ feedback }}</p>
      <p v-if="loading" role="status">正在读取班次</p>
      <template v-if="!selected">
        <navigator v-if="todo" class="mobile-link" url="/pages/employer-shifts/index" open-type="redirect">查看全部班次</navigator>
        <view v-for="shift in shifts" :key="shift.shiftId" class="mobile-card mobile-stack">
          <h2 class="mobile-card-title">{{ timeLabel(shift.startAt) }} 至 {{ timeLabel(shift.endAt) }}</h2>
          <p>班次 {{ shift.shiftId }} · 空缺 {{ shift.remainingSeats }}</p>
          <NativeActionButton class="mobile-choice" @click="open(shift)">查看班次</NativeActionButton>
        </view>
        <p v-if="!loading && !shifts.length && !error" role="status">暂无班次</p>
        <view v-if="todo && total > 20" class="mobile-actions">
          <NativeActionButton class="mobile-choice" :disabled="loading || page <= 1" @click="page--; load()">上一页</NativeActionButton>
          <NativeActionButton class="mobile-choice" :disabled="loading || page * 20 >= total" @click="page++; load()">下一页</NativeActionButton>
        </view>
        <navigator class="mobile-link" url="/pages/qualification/index" open-type="redirect">查看入驻进度</navigator>
        <navigator class="mobile-link" url="/pages/messages/index">查看消息</navigator>
        <navigator class="mobile-link" url="/pages/employer-work-hours/index">工时审核</navigator>
      </template>
      <template v-else>
        <NativeActionButton class="mobile-link" @click="focused = ''; selected = undefined; action = undefined; load()">返回班次列表</NativeActionButton>
        <view v-if="!loading && (!error || !todo || action)" class="mobile-card mobile-stack">
          <h2 class="mobile-card-title">班次 {{ selected.shiftId }}</h2>
          <p>{{ timeLabel(selected.startAt) }} 至 {{ timeLabel(selected.endAt) }} · 空缺 {{ selected.remainingSeats }}</p>
          <NativeActionButton v-if="!todo && selected.status === 'OPEN'" class="mobile-choice" @click="begin('cancel',selected.shiftId)">整班取消</NativeActionButton>
          <template v-if="!todo || todo === 'APPLICATION' || todo === 'WAITLIST'">
          <h3 class="mobile-card-subtitle">报名与候补</h3>
          <p v-if="!candidates.length">暂无报名</p>
          <view v-for="item in candidates" :key="item.applicationId" class="mobile-subsection">
            <p>{{ item.student?.displayName }} · {{ labels[item.status] }}{{ item.hasTimeConflict ? ' · 时间冲突' : '' }}</p>
            <view class="mobile-actions">
              <NativeActionButton v-if="item.status === 'PENDING'" class="mobile-choice" :disabled="saving || item.hasTimeConflict" @click="application(item,'HIRE')">录用</NativeActionButton>
              <NativeActionButton v-if="item.status === 'PENDING'" class="mobile-choice" :disabled="saving" @click="application(item,'REJECT')">拒绝</NativeActionButton>
              <NativeActionButton v-if="item.status === 'WAITLISTED'" class="mobile-choice" :disabled="saving || selected.remainingSeats < 1" @click="invite(item)">发补位邀请</NativeActionButton>
            </view>
          </view>
          </template>
          <template v-if="!todo">
          <h3 class="mobile-card-subtitle">排班与请假</h3>
          <p v-if="!roster.length">暂无录用</p>
          <view v-for="item in roster" :key="item.assignmentId" class="mobile-subsection">
            <p>{{ item.displayName }} · {{ labels[item.status] }}</p>
            <NativeActionButton v-if="item.status === 'ACTIVE'" class="mobile-choice" @click="begin('move',item.assignmentId)">发起调班</NativeActionButton>
          </view>
          </template>
          <view v-for="leave in leaves" :key="leave.requestId" class="mobile-subsection">
            <p>请假 · {{ leave.reason }} · {{ labels[leave.status] }}</p>
            <view v-if="leave.status === 'PENDING'" class="mobile-actions">
              <NativeActionButton class="mobile-choice" :disabled="saving" @click="confirm('批准请假并释放名额？',async () => { await decideLeave(leave.requestId,'APPROVE'); return '请假已批准' })">批准请假</NativeActionButton>
              <NativeActionButton class="mobile-choice" :disabled="saving" @click="confirm('拒绝该请假申请？',async () => { await decideLeave(leave.requestId,'REJECT'); return '请假已拒绝' })">拒绝请假</NativeActionButton>
            </view>
          </view>
          <template v-if="!todo || todo === 'SHIFT_CHANGE'">
          <h3 class="mobile-card-subtitle">调班答复</h3>
          <p v-if="!changes.length">暂无调班请求</p>
          <view v-for="change in changes" :key="change.requestId" class="mobile-subsection">
            <p>{{ timeLabel(change.fromShift.startAt) }} → {{ timeLabel(change.toShift.startAt) }}</p>
            <p>{{ shiftChangeLabels[change.status] }}{{ change.respondedAt ? ' · ' + timeLabel(change.respondedAt) : '' }}</p>
          </view>
          </template>
          <template v-if="!todo">
          <h3 class="mobile-card-subtitle">现场考勤</h3>
          <p v-if="!attendance.length">暂无考勤</p>
          <view v-for="item in attendance" :key="item.assignmentId" class="mobile-subsection">
            <p>{{ item.displayName }} · {{ attendanceLabels[item.status] }}</p>
            <p v-if="item.flags.length">{{ item.flags.map(flag => attendanceLabels[flag]).join(' · ') }}</p>
            <NativeActionButton v-if="item.status === 'NEEDS_REVIEW' && Date.now() >= Date.parse(item.makeupDeadlineAt)"
              class="mobile-choice" @click="begin('noShow',item.assignmentId)">核实未到岗</NativeActionButton>
          </view>
          </template>
          <p v-if="(todo === 'MAKEUP_REVIEW' || todo === 'LEAVE_REVIEW') && !detailTotal">暂无待处理事项</p>
          <view v-for="item in makeups" :key="item.makeupId" class="mobile-subsection">
            <p>{{ item.action === 'CHECK_IN' ? '补签到' : '补签退' }} · {{ timeLabel(item.occurredAt) }} · {{ item.reason }}</p>
            <view v-if="item.status === 'PENDING'" class="mobile-actions">
              <NativeActionButton class="mobile-choice" :disabled="saving" @click="confirm('确认补报时间属实？',async () => { await reviewMakeup(item.makeupId,'APPROVE'); return '补报已核实' })">核实通过</NativeActionButton>
              <NativeActionButton class="mobile-choice" :disabled="saving" @click="begin('makeup',item.makeupId)">驳回补报</NativeActionButton>
            </view>
          </view>
          <view v-if="todo && detailTotal > 20" class="mobile-actions">
            <NativeActionButton class="mobile-choice" :disabled="saving || detailPage <= 1" @click="open(selected, detailPage - 1)">上一页</NativeActionButton>
            <NativeActionButton class="mobile-choice" :disabled="saving || detailPage * 20 >= detailTotal" @click="open(selected, detailPage + 1)">下一页</NativeActionButton>
          </view>
        </view>
        <view v-if="action" class="mobile-card mobile-stack">
          <h2 class="mobile-card-title">{{ action.type === 'cancel' ? '整班取消' : action.type === 'move' ? '发起调班' : action.type === 'noShow' ? '确认未到岗' : '驳回补报' }}</h2>
          <view v-if="action.type === 'move'" class="mobile-field"><text>目标班次</text>
          <!-- #ifdef H5 -->
          <select v-model="destination" aria-label="目标班次" class="mobile-input">
            <option value="" disabled>请选择</option>
            <option v-for="item in shifts.filter(row => row.status === 'OPEN' && row.shiftId !== selected?.shiftId)" :key="item.shiftId" :value="item.shiftId">{{ timeLabel(item.startAt) }} · 空缺 {{ item.remainingSeats }}</option>
          </select>
          <!-- #endif -->
          <!-- #ifdef MP-WEIXIN -->
          <picker :range="shifts.filter(row => row.status === 'OPEN' && row.shiftId !== selected?.shiftId).map(item => timeLabel(item.startAt) + ' · 空缺 ' + item.remainingSeats)" @change="destination = shifts.filter(row => row.status === 'OPEN' && row.shiftId !== selected?.shiftId)[Number($event.detail.value)]?.shiftId || ''"><view class="mobile-input">{{ shifts.find(item => item.shiftId === destination) ? timeLabel(shifts.find(item => item.shiftId === destination)!.startAt) : '请选择' }}</view></picker>
          <!-- #endif -->
          </view>
          <view class="mobile-field"><text>办理原因</text><NativeTextInput v-model="reason" aria-label="办理原因" class="mobile-input" maxlength="1000" /></view>
          <NativeActionButton class="mobile-primary" :disabled="saving" @click="submitReason">提交</NativeActionButton>
          <NativeActionButton class="mobile-link" @click="action = undefined">返回</NativeActionButton>
        </view>
      </template>
    </main>
  </view>
</template>
