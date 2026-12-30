<script setup lang="ts">
import { ApiError, errorMessage } from '@xiaofeng/api'
import { punchWindow, locateOnce, newPunchRequestId, keepPunchAttemptForRetry } from '../../components/punchWindow'
import { onShow, onHide, onUnload } from '@dcloudio/uni-app'
import { locationIssues, punchAtAssignment, addMakeup, attendanceLabels, myAttendance, myAttendanceDetail, type Action, type Attendance } from '@xiaofeng/api/attendance'
import { chinaTime, shiftPeriod, timeLabel, getMyShift, type MyShift } from '@xiaofeng/api/recruitment'
import { reactive, ref } from 'vue'
import StudentNav from '../../components/StudentNav.vue'
import { useH5PageQuery } from '../../components/useH5PageQuery'
import { NativeActionButton, NativeForm, NativeTextInput } from '../../components/nativeControls'

const now = ref(Date.now())
const punching = ref('')
const pendingPunch = ref<{ key: string; request: { action: Action; locationStatus: 'LOCATED'|'DENIED'|'TIMEOUT'|'UNAVAILABLE'; requestId: string } }>()
let tick: ReturnType<typeof setInterval> | undefined
let generation = 0
function stop() {
  generation++
  clearInterval(tick)
  punching.value = ''
}
onHide(stop)
onUnload(stop)
onShow(() => {
  now.value = Date.now()
  clearInterval(tick)
  tick = setInterval(() => { now.value = Date.now() }, 1000)
})

function otherFlags(item: Attendance) {
  return item.flags.filter(flag => !flag.includes('LOCATION')).map(flag => attendanceLabels[flag] || flag).join(' · ')
}

function period(time: number, item: Attendance) {
  const label = timeLabel(new Date(time).toISOString())
  return label.slice(0, 10) === timeLabel(item.startAt).slice(0, 10) ? label.slice(11) : label.slice(5)
}

function verifiedPeriod(item: Attendance) {
  const { effectiveCheckInAt: start, effectiveCheckOutAt: end } = item
  if (start && end) return shiftPeriod(start, end)
  return (start ? timeLabel(start) : '—') + ' 至 ' + (end ? timeLabel(end) : '—')
}
function punchPeriod(item: Attendance) {
  const win = punchWindow(item, now.value)
  return '签到 ' + period(win.inStart, item) + ' 至 ' + period(win.end, item) + ' 前'
}
function exitPeriod(item: Attendance) {
  const win = punchWindow(item, now.value)
  return '签退 ' + period(win.outStart, item) + (item.effectiveCheckInAt || item.checkInAt ? ' 后' : ' 起') + ' 至 ' + period(win.outEnd, item)
}
async function punch(item:Attendance,action:Action){
  if (punching.value || saving.value) return
  const current = generation
  const eligible=()=>{const w=punchWindow(item, Date.now());return action==='CHECK_IN'?w.canIn:w.canOut}
  const key = item.assignmentId + ':' + action
  const saved = pendingPunch.value?.key === key ? pendingPunch.value.request : undefined
  if (!saved && !eligible()) { error.value='当前不在可打卡时段，请刷新记录';return }
  error.value=''
  feedback.value=''
  punching.value=item.assignmentId
  try {
    let request = saved
    if (!request) {
      const locationStatus = await locateOnce()
      if (current !== generation) return
      if (!eligible()) { error.value='已超出打卡时段，请刷新记录'; return }
      request = { action, locationStatus, requestId: newPunchRequestId() }
      pendingPunch.value = { key, request }
    }
    const {data}=await punchAtAssignment(item.assignmentId,request)
    if(current!==generation)return
    if(data.attendance?.assignmentId!==item.assignmentId || data.action!==action || !data.recordedAt) {
      pendingPunch.value = undefined
      error.value='未取得有效打卡回执，请重新查询记录';return
    }
    const recordedLocation = action === 'CHECK_IN' ? data.attendance.checkInLocationStatus : data.attendance.checkOutLocationStatus
    pendingPunch.value = undefined
    feedback.value=(action==='CHECK_IN'?'已签到':'已签退')+' · '+timeLabel(data.recordedAt)+(recordedLocation && recordedLocation !== 'LOCATED' ? ' · 定位异常' : '')
    await load()
  } catch(e){
    if(current!==generation)return
    const status = e instanceof ApiError ? e.status : 0
    if (!keepPunchAttemptForRetry(status)) pendingPunch.value = undefined
    error.value = e instanceof ApiError && [404, 409].includes(e.status) && ['NOT_FOUND','ATTENDANCE_NO_MATCH','STATE_CONFLICT'].includes(e.code)
      ? errorMessage(e) + '，本次未确认，请先刷新考勤记录'
      : errorMessage(e) + (keepPunchAttemptForRetry(status) ? '，本次结果未确认，可重试同一次打卡' : '，本次未确认')
  } finally {if(current===generation)punching.value=''}
}

const items = ref<Attendance[]>([])
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const feedback = ref('')
const editing = ref('')
const form = reactive<{action:Action; occurredAt:string; reason:string}>({ action:'CHECK_IN', occurredAt:'', reason:'' })
const page = ref(1)
const total = ref(0)
const focused = ref('')
const shift=ref<MyShift>()
let version=0

async function load() {
  const seq=++version
  shift.value=undefined
  loading.value = true
  error.value = ''
  try {
    if (focused.value) {
      const {data}=await myAttendanceDetail(focused.value)
      if(seq!==version)return
      items.value=[data]
      settlePendingPunch()
      const match=await getMyShift(data.shiftId).catch(()=>undefined)
      if(seq!==version)return
      if(match?.data.assignment?.assignmentId===data.assignmentId)shift.value=match.data
      total.value = 1
      return
    }
    const { data } = await myAttendance(page.value)
    if(seq!==version)return
    items.value = data.items
    total.value = data.total
    settlePendingPunch()
  } catch (failure) {
    if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') uni.reLaunch({url:'/pages/login/index'})
    else if (failure instanceof ApiError && failure.code === 'QUALIFICATION_REQUIRED') uni.redirectTo({url:'/pages/qualification/index'})
    error.value = errorMessage(failure)
  } finally { if(seq===version)loading.value = false }
}

function settlePendingPunch() {
  const pending = pendingPunch.value
  if (!pending) return
  const item = items.value.find(row => pending.key.startsWith(row.assignmentId + ':'))
  if (!item) return
  const recorded = pending.request.action === 'CHECK_IN'
    ? item.checkInAt || item.effectiveCheckInAt : item.checkOutAt || item.effectiveCheckOutAt
  if (recorded) pendingPunch.value = undefined
}

function isRetrying(item: Attendance, action: Action) {
  return pendingPunch.value?.key === item.assignmentId + ':' + action
}

function punchDisabled(item: Attendance, action: Action) {
  if (punching.value || saving.value) return true
  if (isRetrying(item, action)) return false
  const window = punchWindow(item, now.value)
  return action === 'CHECK_IN' ? !window.canIn : !window.canOut
}

function canMakeup(item: Attendance, action: Action) {
  const time = now.value
  return ['PENDING','PARTIAL','NEEDS_REVIEW'].includes(item.status)
    && time >= Date.parse(item.endAt) && time < Date.parse(item.makeupDeadlineAt)
    && (action === 'CHECK_IN' ? !item.effectiveCheckInAt : !item.effectiveCheckOutAt)
    && !item.makeupRequests.some(row => row.action === action && row.status === 'PENDING')
}

function edit(item: Attendance, action: Action) {
  editing.value = item.assignmentId
  Object.assign(form, { action, occurredAt:'', reason:'' })
}

async function save() {
  if (saving.value || !editing.value) return
  if (!form.occurredAt || !form.reason.trim()) { error.value = '请填写实际时间和补报原因'; return }
  saving.value = true
  error.value = ''
  try {
    await addMakeup(editing.value, {action:form.action, occurredAt:chinaTime(form.occurredAt), reason:form.reason.trim()})
    feedback.value = '补报已提交'
    editing.value = ''
    await load()
  } catch (failure) { error.value = errorMessage(failure) }
  finally { saving.value = false }
}

useH5PageQuery('/pages/attendance/index', query => { focused.value = query.assignmentId ?? '';page.value=1;feedback.value='';editing.value='' }, load)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header"><h1 class="mobile-title">我的考勤</h1></view><StudentNav />
    <main class="mobile-content">
      <NativeActionButton v-if="focused" class="mobile-link mobile-stack" @click="focused = ''; load()">查看全部考勤</NativeActionButton>
      <p v-if="loading" role="status">正在读取考勤</p>
      <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
      <NativeActionButton v-if="error" class="mobile-link" @click="load">重试</NativeActionButton>
      <p v-if="feedback" role="status">{{ feedback }}</p>
      <p v-if="!loading && !error && !items.length" role="status">暂无考勤记录</p>
      <view v-for="item in items" :key="item.assignmentId" class="mobile-card mobile-stack">
        <view class="record-head">
          <h2 class="mobile-card-title">{{ shiftPeriod(item.startAt, item.endAt) }}</h2>
          <text class="mobile-status" :class="{attention: ['PENDING','PARTIAL'].includes(item.status)}">{{ attendanceLabels[item.status] }}</text>
        </view>
        <p v-if="shift">{{shift.postTitle}} · {{shift.location.name}} · {{shift.location.address}}</p>
        <navigator v-else-if="!focused" :url="'/pages/attendance/index?assignmentId='+item.assignmentId" class="mobile-link record-link">班次 {{item.shiftId}} · 查看考勤详情 ›</navigator>
        <view v-if="['PENDING','PARTIAL'].includes(item.status)" class="punch-panel">
          <view>{{ punchPeriod(item) }}</view>
          <view>{{ exitPeriod(item) }}</view>
          <view class="mobile-hint">北京时间 · 点击时定位，不限距离。定位失败仍可打卡并标记异常，以服务器确认为准。</view>
          <view class="punch-buttons">
            <NativeActionButton class="mobile-choice" :class="{ 'punch-disabled': punchDisabled(item,'CHECK_IN') }" :disabled="punchDisabled(item,'CHECK_IN')" @click="punch(item,'CHECK_IN')">{{ isRetrying(item,'CHECK_IN') ? '重试签到' : '手动签到' }}</NativeActionButton>
            <NativeActionButton class="mobile-choice" :class="{ 'punch-disabled': punchDisabled(item,'CHECK_OUT') }" :disabled="punchDisabled(item,'CHECK_OUT')" @click="punch(item,'CHECK_OUT')">{{ isRetrying(item,'CHECK_OUT') ? '重试签退' : '手动签退' }}</NativeActionButton>
          </view>
          <text v-if="punching === item.assignmentId" role="status">正在定位并等待服务器确认…</text>
        </view>
        <view v-if="locationIssues(item) || otherFlags(item) || item.locationReview" class="punch-notes">
          <view v-if="locationIssues(item)">定位异常 · {{ locationIssues(item) }}</view>
          <view v-if="otherFlags(item)">{{ otherFlags(item) }}</view>
          <view v-if="item.locationReview" class="review-note">单位核实 · {{ item.locationReview.opinion }}</view>
        </view>
        <view v-if="item.checkInAt || item.checkOutAt">
          <view class="record-line"><text>签到</text>{{ item.checkInAt ? timeLabel(item.checkInAt) : '—' }}</view>
          <view class="record-line"><text>签退</text>{{ item.checkOutAt ? timeLabel(item.checkOutAt) : '—' }}</view>
        </view>
        <view v-if="item.effectiveCheckInAt || item.effectiveCheckOutAt" class="record-line">
          <text>核实时间</text>
          <text>{{ verifiedPeriod(item) }}</text>
        </view>
        <p class="mobile-hint">补报截止 {{ timeLabel(item.makeupDeadlineAt) }}</p>
        <p v-for="makeup in item.makeupRequests" :key="makeup.makeupId" class="mobile-hint">
          {{ makeup.action === 'CHECK_IN' ? '补签到' : '补签退' }} · {{ makeup.status === 'PENDING' ? '待核实' : makeup.status === 'APPROVED' ? '已核实' : '已驳回' }}
          {{ makeup.reviewReason ? ' · ' + makeup.reviewReason : '' }}
        </p>
        <view class="mobile-actions">
          <NativeActionButton v-if="canMakeup(item,'CHECK_IN')" class="mobile-choice" @click="edit(item,'CHECK_IN')">补报签到</NativeActionButton>
          <NativeActionButton v-if="canMakeup(item,'CHECK_OUT')" class="mobile-choice" @click="edit(item,'CHECK_OUT')">补报签退</NativeActionButton>
        </view>
        <NativeForm v-if="editing === item.assignmentId" class="mobile-subsection" @submit.prevent="save">
          <h3 class="mobile-card-subtitle">{{ form.action === 'CHECK_IN' ? '补报签到' : '补报签退' }}</h3>
          <view class="mobile-field"><text>实际时间（北京时间）</text><NativeTextInput v-model="form.occurredAt" type="datetime-local" aria-label="实际时间" class="mobile-input" /></view>
          <view class="mobile-field"><text>补报原因</text><NativeTextInput v-model="form.reason" aria-label="补报原因" class="mobile-input" maxlength="1000" /></view>
          <NativeActionButton class="mobile-primary" type="submit" :disabled="saving">提交补报</NativeActionButton>
        </NativeForm>
      </view>
      <view v-if="total > 20" class="mobile-actions">
        <NativeActionButton class="mobile-choice" :disabled="page <= 1" @click="page--; load()">上一页</NativeActionButton>
        <NativeActionButton class="mobile-choice" :disabled="page * 20 >= total" @click="page++; load()">下一页</NativeActionButton>
      </view>
    </main>
  </view>
</template>

<style scoped>
.punch-panel, .punch-notes { padding:12px; border-radius:12px; margin:8px 0 12px; font-size:14px; line-height:1.75; background:#f2f7f4; color:#133f36; font-variant-numeric:tabular-nums }
.punch-panel .mobile-hint { margin:6px 0 10px }
.punch-buttons { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:8px }
.punch-panel .mobile-choice { background:#12584c; color:white }
.punch-panel .punch-disabled { background:#e3eae6; color:#586962; border-color:transparent; opacity:1 }
.punch-notes, .record-head .attention { color:#814606; background:#fff4d9 }
.review-note { color:#453e30; margin-top:4px; overflow-wrap:anywhere }
.record-line { display:flex; justify-content:space-between; gap:10px; margin:5px 0; font-size:14px; text-align:right; font-variant-numeric:tabular-nums }
.record-line>text:first-child,.record-line>uni-text:first-child { flex:none; color:#546b67 }
</style>
