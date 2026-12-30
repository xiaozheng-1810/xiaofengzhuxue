<script setup lang="ts">
import { ApiError, errorMessage } from '@xiaofeng/api'
import { addDispute, addExtraWork, confirmWork, getConfirmedWorkSummary, getWork, workDetail, workLabels, type WorkHours } from '@xiaofeng/api/attendance'
import { myAttendanceDetail, type Attendance } from '@xiaofeng/api/attendance'
import { chinaTime, getMyShift, shiftPeriod, timeLabel, type MyShift } from '@xiaofeng/api/recruitment'
import { reactive, ref } from 'vue'
import HoursBreakdown from '../../components/HoursBreakdown.vue'
import StudentNav from '../../components/StudentNav.vue'
import { useH5PageQuery } from '../../components/useH5PageQuery'
import { NativeActionButton, NativeForm, NativeTextInput } from '../../components/nativeControls'

const historyLabels:Record<string,string> = {
  STUDENT_CONFIRM:'学生确认',WORK_DISPUTE:'提出异议',WORK_DISPUTE_RESOLVE:'异议处理',
  UNIT_AUDIT:'单位审核',CENTER_REVIEW:'中心复核',WORK_CORRECTION:'修订',
  CONFIRMED:'已确认',OPEN:'待处理',RESOLVED:'已处理',SUBMITTED:'已提交',RETURNED:'已退回',...workLabels,
}
const month = ref('')
const status = ref<string>()
const items = ref<WorkHours[]>([])
const summary = ref<{ month: string; confirmedMinutes: number }>()
const summaryError = ref('')
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const feedback = ref('')
const page = ref(1)
const total = ref(0)
const focused = ref('')
const attendance = ref<Attendance>()
const shift = ref<MyShift>()
let sequence = 0
const edit = ref<{ id:string; type:'extra'|'dispute' }>()
const form = reactive({startAt:'',endAt:'',reason:''})

async function load() {
  const version = ++sequence
  loading.value = true
  error.value = ''
  items.value = []
  total.value = 0
  attendance.value = undefined
  shift.value = undefined
  summary.value = undefined
  summaryError.value = ''
  try {
    if (focused.value) {
      const { data } = await workDetail(focused.value)
      if (version !== sequence) return
      const [punch, assignment] = await Promise.allSettled([myAttendanceDetail(data.assignmentId), getMyShift(data.shiftId)])
      if (version !== sequence) return
      if (punch.status === 'fulfilled') attendance.value = punch.value.data
      if (assignment.status === 'fulfilled' && assignment.value.data.assignment?.assignmentId === data.assignmentId) shift.value = assignment.value.data
      items.value = [data]
      total.value = 1
      return
    }
    const [list, totals] = await Promise.allSettled([
      getWork('me', { month: month.value, page: page.value, status: status.value }),
      getConfirmedWorkSummary(month.value),
    ])
    if (version !== sequence) return
    if (list.status === 'rejected') throw list.reason
    const { data } = list.value
    items.value = data.items
    total.value = data.total
    if (totals.status === 'fulfilled') summary.value = totals.value.data
    else summaryError.value = errorMessage(totals.reason)
  } catch (failure) {
    if (version !== sequence) return
    if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') uni.reLaunch({url:'/pages/login/index'})
    else if (failure instanceof ApiError && failure.code === 'QUALIFICATION_REQUIRED') uni.redirectTo({url:'/pages/qualification/index'})
    error.value = errorMessage(failure)
  } finally { if (version === sequence) loading.value = false }
}

async function open(id:string,type:'extra'|'dispute') {
  edit.value = {id,type}
  Object.assign(form, {startAt:'',endAt:'',reason:''})
}

async function run(action: () => Promise<string>) {
  if (saving.value) return
  saving.value = true
  error.value = ''
  try { feedback.value = await action(); await load() }
  catch (failure) { error.value = errorMessage(failure) }
  finally { saving.value = false }
}

function submit() {
  const item = edit.value
  if (!item || saving.value) return
  if (!form.reason.trim() || (item.type === 'extra' && (!form.startAt || !form.endAt))) {
    error.value = '请填写完整资料'
    return
  }
  if (item.type === 'extra' && form.endAt <= form.startAt) {
    error.value = '结束时间须晚于开始时间'
    return
  }
  void run(async () => {
    if (item.type === 'extra') await addExtraWork(item.id, {startAt:chinaTime(form.startAt),endAt:chinaTime(form.endAt),reason:form.reason.trim()})
    else await addDispute(item.id, form.reason.trim())
    edit.value = undefined
    return item.type === 'extra' ? '额外工时已申报' : '工时异议已提交'
  })
}

function showDetail(id: string) {
  uni.navigateTo({ url: '/pages/work-hours/index?workHoursId=' + encodeURIComponent(id) })
}

function confirm(id: string) {
  uni.showModal({ title:'确认工时', content:'提交后交由用工方审核。', success: (result) => {
    if (result.confirm) void run(async () => { await confirmWork(id); return '工时已确认' })
  } })
}

useH5PageQuery('/pages/work-hours/index', query => {
  month.value = query.month && /^\d{4}-\d{2}$/.test(query.month) ? query.month : ''
  focused.value = query.workHoursId ?? ''
  status.value = query.status === 'PENDING_STUDENT' ? query.status : undefined
  feedback.value = ''
  edit.value = undefined
  page.value = 1
}, load)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header"><h1 class="mobile-title">{{ focused ? '工时详情' : status ? '待确认工时' : '我的工时' }}</h1></view><StudentNav />
    <main class="mobile-content">
      <navigator v-if="focused" class="mobile-link mobile-stack" url="/pages/work-hours/index" open-type="redirect">查看全部工时</navigator>
      <NativeForm v-else class="mobile-card mobile-stack" @submit.prevent="page = 1; load()">
        <view class="month-query">
          <view class="mobile-field"><text>所属月份</text><NativeTextInput v-model="month" type="month" aria-label="所属月份" class="mobile-input" /></view>
          <NativeActionButton class="mobile-primary" type="submit">查询工时</NativeActionButton>
          <NativeActionButton class="mobile-link" @click="status = status ? undefined : 'PENDING_STUDENT'; page = 1; load()">{{ status ? '查看全部状态' : '只看待确认' }}</NativeActionButton>
        </view>
      </NativeForm>
      <section v-if="summary" class="mobile-card mobile-stack v2-between work-summary">
        <h2 class="mobile-card-title">{{ summary.month }} 已确认工时</h2>
        <text class="mobile-value">{{ summary.confirmedMinutes }} 分钟</text>
      </section>
      <p v-if="summaryError" class="mobile-error" role="alert">{{ summaryError }}</p>
      <p v-if="error && !edit" class="mobile-error" role="alert">{{ error }}</p>
      <p v-if="feedback" role="status">{{ feedback }}</p>
      <p v-if="loading" role="status">正在读取工时</p>
      <p v-else-if="!items.length && !error" role="status">暂无工时记录</p>
      <view v-for="item in items" :key="item.workHoursId" class="mobile-card mobile-stack" :class="{ 'work-card': !focused }">
        <view class="record-head">
          <h2 class="mobile-card-title">{{ shift?.postTitle || item.month + ' · 班次 ' + item.shiftId }}</h2>
          <text class="mobile-status">{{ workLabels[item.status] }}</text>
        </view>
        <template v-if="focused">
          <p v-if="shift">{{ shift.location.name }} · {{ item.month }}</p>
          <template v-if="attendance">
            <p>排班 {{ shiftPeriod(attendance.startAt, attendance.endAt) }}</p>
            <p>有效签到 {{ attendance.effectiveCheckInAt ? timeLabel(attendance.effectiveCheckInAt) : '暂无记录' }}</p>
            <p>有效签退 {{ attendance.effectiveCheckOutAt ? timeLabel(attendance.effectiveCheckOutAt) : '暂无记录' }}</p>
          </template>
          <navigator v-else class="mobile-link" :url="'/pages/attendance/index?assignmentId=' + item.assignmentId">核对考勤记录</navigator>
        </template>
        <HoursBreakdown :item="item" />
        <p v-if="item.dispute" class="mobile-hint">异议 {{ item.dispute.reason }}{{ item.dispute.opinion ? ' · ' + item.dispute.opinion : '' }}</p>
        <p v-for="extra in item.extras" :key="extra.extraId" class="mobile-hint">
          额外工时 {{ shiftPeriod(extra.startAt, extra.endAt) }} · {{ extra.reason }}
        </p>
        <NativeActionButton v-if="!focused" class="mobile-link record-link detail-link" @click="showDetail(item.workHoursId)">查看工时详情</NativeActionButton>
        <view v-if="focused && item.history?.length" class="mobile-subsection">
          <h3 class="mobile-card-subtitle">处理记录</h3>
          <view class="mobile-history">
          <view v-for="record in item.history" :key="record.at+record.action" class="mobile-history-item">
            <p>{{historyLabels[record.action]||record.action}} · {{historyLabels[record.conclusion]||record.conclusion}}</p>
            <view class="mobile-hint">{{ timeLabel(record.at) }}</view>
            <view v-if="record.reason" class="mobile-history-reason">{{ record.reason }}</view>
          </view>
          </view>
        </view>
        <view v-if="focused && item.status === 'PENDING_STUDENT' && !edit" class="mobile-actions">
          <NativeActionButton class="mobile-choice" :disabled="saving" @click="open(item.workHoursId,'extra')">申报额外工时</NativeActionButton>
          <NativeActionButton class="mobile-choice" :disabled="saving" @click="open(item.workHoursId,'dispute')">提出异议</NativeActionButton>
          <NativeActionButton class="mobile-choice chosen" :disabled="saving" @click="confirm(item.workHoursId)">确认工时</NativeActionButton>
        </view>
        <NativeForm v-if="edit?.id === item.workHoursId" class="mobile-subsection" @submit.prevent="submit">
          <template v-if="edit.type === 'extra'">
            <view class="mobile-field"><text>开始时间（北京时间）</text><NativeTextInput v-model="form.startAt" type="datetime-local" aria-label="开始时间" class="mobile-input" /></view>
            <view class="mobile-field"><text>结束时间（北京时间）</text><NativeTextInput v-model="form.endAt" type="datetime-local" aria-label="结束时间" class="mobile-input" /></view>
          </template>
          <view class="mobile-field"><text>原因</text><NativeTextInput v-model="form.reason" aria-label="原因" class="mobile-input" maxlength="1000" /></view>
          <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
          <NativeActionButton class="mobile-primary" type="submit" :disabled="saving">{{ edit.type === 'extra' ? '提交额外工时' : '提交异议' }}</NativeActionButton>
          <NativeActionButton class="mobile-link" :disabled="saving" @click="edit = undefined; error = ''">取消</NativeActionButton>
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
.work-summary { flex-wrap:wrap; gap:6px }
.work-summary .mobile-card-title { margin:0; font-size:16px }
.work-card { position: relative; }
.detail-link { margin-inline: 0; }
.detail-link::after { content: ''; position: absolute; inset: 0; }
</style>
