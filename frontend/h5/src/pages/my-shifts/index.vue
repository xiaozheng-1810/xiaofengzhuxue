<script setup lang="ts">
import { ApiError, errorMessage } from '@xiaofeng/api'
import { getMyShift, getMyShifts, respondInvitation, respondShiftChange, submitLeave, timeLabel, withdrawApplication,
  type MyShift } from '@xiaofeng/api/recruitment'
import { getPendingChanges, getPendingInvitations, todoLabels } from '@xiaofeng/api/dashboard'
import type { Invitation, ShiftChange } from '@xiaofeng/api/recruitment'
import { computed, ref } from 'vue'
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
const day = 86_400_000
const chinaOffset = 8 * 3_600_000
const today = Math.floor((Date.now()+chinaOffset)/day)*day
const monday = ref(today - ((new Date(today).getUTCDay()+6)%7)*day)
const chosenDay=ref<number>()
const weekly=ref(false)
const dateKey=(date:number)=>new Date(date).toISOString().slice(0,10)
const days=computed(()=>Array.from('一二三四五六日',(label,i)=>{
  const at=monday.value+i*day
  return {label,at,number:dateKey(at).slice(-2),today:at===today}
}))
function interval(){
  if(!weekly.value)return {}
  const date=chosenDay.value??monday.value
  const until=date+(chosenDay.value===undefined?7:1)*day
  return {from:dateKey(date)+'T00:00:00+08:00',to:dateKey(until)+'T00:00:00+08:00'}
}
function selectRange(enabled:boolean, move=0, at?:number){
  if(sending.value)return
  weekly.value=enabled
  monday.value+=move*7*day
  chosenDay.value=at===chosenDay.value?undefined:at
  page.value=1
  requestLeave.value=reason.value=message.value=''
  void load()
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
    total.value = 0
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
    const { data } = await getMyShifts({ view: current.value, page: page.value, ...interval() })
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

function respond(change: ShiftChange, decision: 'ACCEPT' | 'DECLINE') {
  const accept = decision === 'ACCEPT'
  const prompt = accept ? '确认调至 ' + timeLabel(change.toShift.startAt) + '？成功后将释放原班名额。' : '拒绝调班后保留原排班，确定拒绝吗？'
  confirm(prompt, async () => {
    const { data } = await respondShiftChange(change.requestId, decision)
    if (!accept) return '已拒绝调班，原排班保留'
    if (data.request.status !== 'ACCEPTED') return statusNames[data.request.status]
    weekly.value=false
    current.value = 'ASSIGNED'
    focused.value = undefined
    todo.value = undefined
    page.value = 1
    return ['调班已确认', ...data.warnings.map(row => row.month + ' 预计工时超过月上限')].join('。')
  })
}

function changeTab(view: View) {
  current.value = view
  focused.value = undefined
  todo.value = undefined
  page.value = 1
  message.value = ''
  requestLeave.value = reason.value = ''
  void load()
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
  if (query.view === 'ASSIGNED') current.value='ASSIGNED'
  else if (todo.value === 'WAITLIST_INVITATION' || query.view === 'APPLYING') current.value = 'APPLYING'
  else if (query.view === 'ENDED') current.value = 'ENDED'
  page.value = 1
  message.value = ''
  requestLeave.value = reason.value = ''
}, load)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header"><h1 class="mobile-title">我的班次</h1></view><StudentNav />
    <main class="mobile-content">
      <h2 class="mobile-card-title" v-if="todo">{{ todoLabels[todo] }}</h2>
      <NativeActionButton v-if="focused || todo" class="mobile-link mobile-stack" :disabled="sending" @click="changeTab(current)">查看全部班次</NativeActionButton>
      <view v-else class="mobile-stack">
        <view class="shift-tabs">
        <NativeActionButton v-for="item in tabs" :key="item.value" class="mobile-choice"
          :class="{chosen:current === item.value}" :aria-pressed="current === item.value"
          :disabled="sending" @click="changeTab(item.value)">{{ item.label }}</NativeActionButton>
        </view>
        <view class="calendar">
          <view class="v2-between">
            <NativeActionButton class="day-choice" :class="{picked:!weekly}" @click="selectRange(false)">全部日期</NativeActionButton>
            <NativeActionButton class="day-choice" @click="selectRange(true,-1)">‹ 上周</NativeActionButton>
            <NativeActionButton class="day-choice" :class="{picked:weekly && chosenDay===undefined}" @click="selectRange(true)">{{ dateKey(monday).slice(5) }} 起</NativeActionButton>
            <NativeActionButton class="day-choice" @click="selectRange(true,1)">下周 ›</NativeActionButton>
          </view>
          <view class="days">
            <NativeActionButton v-for="d in days" :key="d.at" class="day-choice" :class="{picked:chosenDay===d.at,today:d.today}" :aria-label="dateKey(d.at)" @click="selectRange(true,0,d.at)">
              <view>{{d.label}}</view><strong>{{d.number}}</strong>
            </NativeActionButton>
          </view>
        </view>
        <view class="mobile-switch">
        <navigator class="mobile-link" url="/pages/my-shifts/index?todo=SHIFT_CHANGE">调班请求</navigator>
        <navigator class="mobile-link" url="/pages/my-shifts/index?todo=WAITLIST_INVITATION">补位邀请</navigator></view>
      </view>
      <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
      <p v-if="message" role="status">{{ message }}</p>
      <p v-if="busy" role="status">正在读取班次</p>
      <view v-else-if="!error && !items.length && !invitations.length && !changes.length" class="mobile-card">
        <p role="status">{{ todo ? '暂无待答复事项' : '当前没有此类班次' }}</p>
        <navigator v-if="!todo" class="mobile-link" url="/pages/jobs/index">浏览岗位</navigator>
      </view>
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
          <NativeActionButton class="mobile-choice chosen" :disabled="sending" @click="respond(change, 'ACCEPT')">接受调班</NativeActionButton>
          <NativeActionButton class="mobile-choice" :disabled="sending" @click="respond(change, 'DECLINE')">拒绝调班</NativeActionButton>
        </view>
      </view>
      <view v-for="item in items" :key="item.application.applicationId" class="mobile-card mobile-stack">
        <h2 class="mobile-card-title">{{ item.postTitle }}</h2>
        <p>{{ timeLabel(item.shift.startAt) }} 至 {{ timeLabel(item.shift.endAt) }}</p>
        <p>{{ item.location.name }} · {{ item.location.address }}</p>
        <p class="mobile-status">{{ statusNames[item.assignment?.status ?? item.application.status] }}</p>
        <p v-if="item.assignment">{{ item.assignment.hourlyRate }} 元/小时</p>
        <navigator v-if="item.assignment?.status === 'ACTIVE' || item.assignment?.status === 'COMPLETED'"
          :url="'/pages/attendance/index?assignmentId=' + item.assignment.assignmentId" class="mobile-primary mobile-stack">
          {{ item.assignment.status === 'ACTIVE' ? '前往考勤' : '查看考勤' }}
        </navigator>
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
          <p>调班 · {{ statusNames[change.status] }}</p>
          <p>目标 {{ timeLabel(change.toShift.startAt) }} 至 {{ timeLabel(change.toShift.endAt) }}</p>
          <p v-if="change.status === 'PENDING'">答复截止 {{ timeLabel(change.expiresAt) }}</p>
          <p v-if="change.reason">{{ change.reason }}</p>
          <view v-if="change.status === 'PENDING'" class="mobile-actions">
            <NativeActionButton class="mobile-choice chosen" :disabled="sending" @click="respond(change, 'ACCEPT')">接受调班</NativeActionButton>
            <NativeActionButton class="mobile-choice" :disabled="sending" @click="respond(change, 'DECLINE')">拒绝调班</NativeActionButton>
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

<style scoped>
.shift-tabs {display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:6px}.shift-tabs .mobile-choice {padding:7px 0}.mobile-switch {margin:4px 0}
.calendar{margin-top:16px;padding:8px 6px;border-radius:18px;background:#fff}
.days{display:grid;grid-template-columns:repeat(7,minmax(0,1fr));gap:2px}
.day-choice{display:block;min-height:44px;padding:6px 3px;margin:0;background:none;color:#32483d;border:0;border-radius:14px;font-size:13px;line-height:1.6}
.day-choice strong{font:700 16px Arial}.today{color:#136753;background:#e5f4e9}.day-choice.picked{background:#153e33;color:white}
.calendar .v2-between{gap:2px;margin-bottom:6px}
</style>
