<script setup lang="ts">
import { ApiError, errorMessage } from '@xiaofeng/api'
import { getMyShift, getMyShifts, respondInvitation, respondShiftChange, submitLeave, timeLabel, withdrawApplication,
  type MyShift } from '@xiaofeng/api/recruitment'
import { getPendingChanges, getPendingInvitations, todoLabels } from '@xiaofeng/api/dashboard'
import type { Invitation, ShiftChange } from '@xiaofeng/api/recruitment'
import { ref } from 'vue'
import StudentNav from '../../components/StudentNav.vue'
import { useH5PageQuery } from '../../components/useH5PageQuery'
import { NativeActionButton, NativeTextInput } from '../../components/nativeControls'

type View = 'APPLYING' | 'ASSIGNED' | 'ENDED'
const tabs: { value: View; label: string }[] = [
  {value:'APPLYING',label:'报名中'},{value:'ASSIGNED',label:'已录用'},{value:'ENDED',label:'历史记录'},
]
const statusNames: Record<string, string> = {
  PENDING:'待处理', WAITLISTED:'候补中', HIRED:'已录用', REJECTED:'已拒绝', WITHDRAWN:'已撤回',
  CLOSED:'已关闭', ACTIVE:'有效排班', LEAVE_APPROVED:'请假已获批', MOVED:'已调出', CANCELLED:'已取消',
  COMPLETED:'已结束', EXPIRED:'已过期', ACCEPTED:'已接受', DECLINED:'已拒绝',
}
const current = ref<View>('ASSIGNED')
const items = ref<MyShift[]>([])
const todo = ref<'WAITLIST_INVITATION' | 'SHIFT_CHANGE'>()
const invitations = ref<Invitation[]>([])
const changes = ref<ShiftChange[]>([])
const page = ref(1)
const total = ref(0)
const busy = ref(false)
const sending = ref(false)
const error = ref('')
const message = ref('')
const requestLeave = ref('')
const reason = ref('')
const focused = ref<{ shiftId: string; applicationId?: string }>()
let sequence = 0

async function load() {
  const query = ++sequence
  error.value = ''
  busy.value = true
  try {
    items.value = []
    invitations.value = []
    changes.value = []
    if (todo.value === 'WAITLIST_INVITATION') {
      const { data } = await getPendingInvitations(page.value)
      if (query === sequence) { invitations.value = data.items; total.value = data.total }
      return
    }
    if (todo.value === 'SHIFT_CHANGE') {
      const { data } = await getPendingChanges(page.value)
      if (query === sequence) { changes.value = data.items; total.value = data.total }
      return
    }
    if (focused.value) {
      const { data } = await getMyShift(focused.value.shiftId, focused.value.applicationId)
      if (query === sequence) { items.value = [data]; total.value = 1 }
      return
    }
    const { data } = await getMyShifts({ view: current.value, page: page.value })
    if (query === sequence) { items.value = data.items; total.value = data.total }
  } catch (failure) {
    if (query !== sequence) return
    if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') uni.reLaunch({url:'/pages/login/index'})
    else if (failure instanceof ApiError && failure.code === 'QUALIFICATION_REQUIRED') uni.redirectTo({url:'/pages/qualification/index'})
    error.value = errorMessage(failure)
    items.value = []
  } finally { if (query === sequence) busy.value = false }
}

async function run(task: () => Promise<string>) {
  if (sending.value) return
  sending.value = true
  error.value = ''
  message.value = ''
  try { message.value = await task(); await load() }
  catch (failure) { error.value = errorMessage(failure) }
  finally { sending.value = false }
}

function confirm(text: string, task: () => Promise<string>) {
  uni.showModal({ title:'确认操作', content:text, success: (value) => { if (value.confirm) void run(task) } })
}

function leave(id: string) {
  if (!reason.value.trim()) { error.value = '请填写请假原因'; return }
  void run(async () => { await submitLeave(id, reason.value.trim()); requestLeave.value = ''; reason.value = ''; return '已提交请假申请' })
}

function canLeave(item: MyShift) {
  return item.assignment?.status === 'ACTIVE' && Date.parse(item.shift.startAt) > Date.now()
    && !item.leaveRequests.some(leave => leave.status === 'PENDING')
}

useH5PageQuery('/pages/my-shifts/index', query => {
  focused.value = query.shiftId ? { shiftId: query.shiftId, applicationId: query.applicationId } : undefined
  todo.value = query.todo === 'WAITLIST_INVITATION' || query.todo === 'SHIFT_CHANGE' ? query.todo : undefined
  if (todo.value === 'WAITLIST_INVITATION') current.value = 'APPLYING'
}, load)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header"><h1 class="mobile-title">我的班次</h1></view><StudentNav />
    <main class="mobile-content">
      <h2 class="mobile-card-title" v-if="todo">{{ todoLabels[todo] }}</h2>
      <NativeActionButton v-if="focused || todo" class="mobile-link mobile-stack" @click="focused = undefined; todo = undefined; page = 1; load()">查看全部班次</NativeActionButton>
      <view v-else class="mobile-actions mobile-stack">
        <NativeActionButton v-for="item in tabs" :key="item.value" class="mobile-choice"
          :class="{chosen:current === item.value}" :aria-pressed="current === item.value"
          @click="current = item.value; page = 1; load()">{{ item.label }}</NativeActionButton>
      </view>
      <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
      <p v-if="message" role="status">{{ message }}</p>
      <p v-if="busy" role="status">正在读取班次</p>
      <p v-else-if="!error && !items.length && !invitations.length && !changes.length" role="status">当前没有此类班次</p>
      <view v-for="invite in invitations" :key="invite.invitationId" class="mobile-card mobile-stack">
        <h2 class="mobile-card-title">班次 {{ invite.shiftId }} · 补位邀请</h2>
        <p>答复截止 {{ timeLabel(invite.expiresAt) }}</p>
        <navigator class="mobile-primary" :url="'/pages/my-shifts/index?shiftId=' + invite.shiftId + '&applicationId=' + invite.applicationId">查看班次并答复</navigator>
      </view>
      <view v-for="change in changes" :key="change.requestId" class="mobile-card mobile-stack">
        <h2 class="mobile-card-title">调班请求</h2>
        <p>原班 {{ timeLabel(change.fromShift.startAt) }} 至 {{ timeLabel(change.fromShift.endAt) }}</p>
        <p>目标 {{ timeLabel(change.toShift.startAt) }} 至 {{ timeLabel(change.toShift.endAt) }}</p>
        <p v-if="change.reason">{{ change.reason }}</p>
        <p>答复截止 {{ timeLabel(change.expiresAt) }}</p>
        <view class="mobile-actions">
          <NativeActionButton class="mobile-choice" :disabled="sending" @click="run(async () => { await respondShiftChange(change.requestId,'ACCEPT'); return '调班已确认' })">接受调班</NativeActionButton>
          <NativeActionButton class="mobile-choice" :disabled="sending" @click="run(async () => { await respondShiftChange(change.requestId,'DECLINE'); return '已拒绝调班' })">保留原班</NativeActionButton>
        </view>
      </view>
      <view v-for="item in items" :key="item.application.applicationId" class="mobile-card mobile-stack">
        <h2 class="mobile-card-title">{{ item.postTitle }}</h2>
        <p>{{ timeLabel(item.shift.startAt) }} 至 {{ timeLabel(item.shift.endAt) }}</p>
        <p>{{ item.location.name }} · {{ item.location.address }}</p>
        <p class="mobile-status">{{ statusNames[item.assignment?.status ?? item.application.status] }}</p>
        <p v-if="item.shift.cancelReason || item.application.reason">{{ item.shift.cancelReason || item.application.reason }}</p>
        <NativeActionButton v-if="['PENDING','WAITLISTED'].includes(item.application.status)" class="mobile-choice" :disabled="sending"
          @click="confirm('撤回本班申请？', async () => { await withdrawApplication(item.application.applicationId); return '申请已撤回' })">撤回申请</NativeActionButton>
        <view v-for="invite in item.invitations" :key="invite.invitationId" class="mobile-subsection">
          <p>补位邀请 · {{ statusNames[invite.status] }} · 截止 {{ timeLabel(invite.expiresAt) }}</p>
          <view v-if="invite.status === 'PENDING'" class="mobile-actions">
            <NativeActionButton class="mobile-choice" :disabled="sending" @click="run(async () => { await respondInvitation(invite.invitationId,'ACCEPT'); current = 'ASSIGNED'; return '已接受补位邀请' })">接受补位</NativeActionButton>
            <NativeActionButton class="mobile-choice" :disabled="sending" @click="run(async () => { await respondInvitation(invite.invitationId,'DECLINE'); return '已拒绝补位邀请' })">拒绝补位</NativeActionButton>
          </view>
        </view>
        <view v-for="change in item.shiftChangeRequests" :key="change.requestId" class="mobile-subsection">
          <p>调班 · {{ statusNames[change.status] }} · 目标 {{ timeLabel(change.toShift.startAt) }}</p>
          <p v-if="change.reason">{{ change.reason }}</p>
          <view v-if="change.status === 'PENDING'" class="mobile-actions">
            <NativeActionButton class="mobile-choice" :disabled="sending" @click="run(async () => { await respondShiftChange(change.requestId,'ACCEPT'); return '调班已确认' })">接受调班</NativeActionButton>
            <NativeActionButton class="mobile-choice" :disabled="sending" @click="run(async () => { await respondShiftChange(change.requestId,'DECLINE'); return '已拒绝调班' })">保留原班</NativeActionButton>
          </view>
        </view>
        <p v-for="leaveItem in item.leaveRequests" :key="leaveItem.requestId" class="mobile-hint">
          请假 · {{ statusNames[leaveItem.status] ?? (leaveItem.status === 'APPROVED' ? '已批准' : leaveItem.status) }}{{ leaveItem.reviewReason ? ' · ' + leaveItem.reviewReason : '' }}
        </p>
        <template v-if="item.assignment && canLeave(item)">
          <NativeActionButton v-if="requestLeave !== item.assignment.assignmentId" class="mobile-choice"
            @click="requestLeave = item.assignment.assignmentId; reason = ''">申请请假</NativeActionButton>
          <view v-else class="mobile-subsection">
            <NativeTextInput v-model="reason" aria-label="请假原因" class="mobile-input" maxlength="1000" />
            <NativeActionButton class="mobile-primary" :disabled="sending" @click="leave(item.assignment.assignmentId)">提交请假</NativeActionButton>
          </view>
        </template>
      </view>
      <view v-if="total > 20" class="mobile-actions">
        <NativeActionButton class="mobile-choice" :disabled="page <= 1" @click="page--; load()">上一页</NativeActionButton>
        <NativeActionButton class="mobile-choice" :disabled="page * 20 >= total" @click="page++; load()">下一页</NativeActionButton>
      </view>
    </main>
  </view>
</template>
