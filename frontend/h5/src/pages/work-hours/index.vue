<script setup lang="ts">
import { ApiError, errorMessage, isDemoMode } from '@xiaofeng/api'
import { addDispute, addExtraWork, confirmWork, getConfirmedWorkSummary, getWork, workDetail, workLabels, type WorkHours } from '@xiaofeng/api/attendance'
import { myAttendanceDetail } from '@xiaofeng/api/attendance'
import { beijingInput, chinaTime, timeLabel } from '@xiaofeng/api/recruitment'
import { reactive, ref } from 'vue'
import StudentNav from '../../components/StudentNav.vue'
import { useH5PageQuery } from '../../components/useH5PageQuery'
import { NativeActionButton, NativeForm, NativeTextInput } from '../../components/nativeControls'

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
const edit = ref<{ id:string; type:'extra'|'dispute' }>()
const form = reactive({startAt:'',endAt:'',reason:''})

async function load() {
  loading.value = true
  error.value = ''
  summary.value = undefined
  summaryError.value = ''
  try {
    if (focused.value) {
      items.value = [(await workDetail(focused.value)).data]
      total.value = 1
      return
    }
    const [list, totals] = await Promise.allSettled([
      getWork('me', { month: month.value, page: page.value, status: status.value }),
      getConfirmedWorkSummary(month.value),
    ])
    if (list.status === 'rejected') throw list.reason
    const { data } = list.value
    items.value = data.items
    total.value = data.total
    if (totals.status === 'fulfilled') summary.value = totals.value.data
    else summaryError.value = errorMessage(totals.reason)
  } catch (failure) {
    if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') uni.reLaunch({url:'/pages/login/index'})
    else if (failure instanceof ApiError && failure.code === 'QUALIFICATION_REQUIRED') uni.redirectTo({url:'/pages/qualification/index'})
    error.value = errorMessage(failure)
  } finally { loading.value = false }
}

async function open(id:string,type:'extra'|'dispute') {
  edit.value = {id,type}
  Object.assign(form, {startAt:'',endAt:'',reason:''})
  if (isDemoMode() && type === 'extra') {
    const item = items.value.find(row => row.workHoursId === id)
    if (!item) return
    try {
      const { data } = await myAttendanceDetail(item.assignmentId)
      const start = Math.ceil(Date.parse(data.endAt) / 60000) * 60000
      form.startAt = beijingInput(new Date(start).toISOString()).slice(0,16)
      form.endAt = beijingInput(new Date(start + 600000).toISOString()).slice(0,16)
    } catch (failure) { error.value = errorMessage(failure) }
  }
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
  void run(async () => {
    if (item.type === 'extra') await addExtraWork(item.id, {startAt:chinaTime(form.startAt),endAt:chinaTime(form.endAt),reason:form.reason.trim()})
    else await addDispute(item.id, form.reason.trim())
    edit.value = undefined
    return item.type === 'extra' ? '额外工时已申报' : '工时异议已提交'
  })
}

function confirm(id: string) {
  uni.showModal({ title:'确认工时', content:'提交后交由用工方审核。', success: (result) => {
    if (result.confirm) void run(async () => { await confirmWork(id); return '工时已确认' })
  } })
}

useH5PageQuery('/pages/work-hours/index', query => {
  if (query.month && /^\d{4}-\d{2}$/.test(query.month)) month.value = query.month
  focused.value = query.workHoursId ?? ''
  status.value = query.status === 'PENDING_STUDENT' ? query.status : undefined
}, load)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header"><h1 class="mobile-title">{{ status ? '待确认工时' : '我的工时' }}</h1></view><StudentNav />
    <main class="mobile-content">
      <NativeActionButton v-if="focused" class="mobile-link mobile-stack" @click="focused = ''; load()">查看全部工时</NativeActionButton>
      <NativeForm v-else class="mobile-card mobile-stack" @submit.prevent="page = 1; load()">
        <view class="mobile-field"><text>所属月份</text><NativeTextInput v-model="month" type="month" aria-label="所属月份" class="mobile-input" /></view>
        <NativeActionButton class="mobile-primary" type="submit">查询工时</NativeActionButton>
      </NativeForm>
      <section v-if="summary" class="mobile-card mobile-stack">
        <h2 class="mobile-card-title">{{ summary.month }} 已确认工时</h2>
        <p>{{ summary.confirmedMinutes }} 分钟</p>
      </section>
      <p v-if="summaryError" class="mobile-error" role="alert">{{ summaryError }}</p>
      <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
      <p v-if="feedback" role="status">{{ feedback }}</p>
      <p v-if="loading" role="status">正在读取工时</p>
      <p v-else-if="!items.length && !error" role="status">暂无工时记录</p>
      <view v-for="item in items" :key="item.workHoursId" class="mobile-card mobile-stack">
        <h2 class="mobile-card-title">{{ item.month }} · 班次 {{ item.shiftId }}</h2>
        <p class="mobile-status">{{ workLabels[item.status] }}</p>
        <p>班内 {{ item.inShiftMinutes }} 分钟 · 额外 {{ item.extraMinutes }} 分钟</p>
        <p v-if="item.finalPayableMinutes !== undefined">计薪 {{ item.finalPayableMinutes }} 分钟</p>
        <p v-if="item.dispute" class="mobile-hint">异议 {{ item.dispute.reason }}{{ item.dispute.opinion ? ' · ' + item.dispute.opinion : '' }}</p>
        <p v-for="extra in item.extras" :key="extra.extraId" class="mobile-hint">
          额外工时 {{ timeLabel(extra.startAt) }} 至 {{ timeLabel(extra.endAt) }} · {{ extra.reason }}
        </p>
        <view v-if="item.status === 'PENDING_STUDENT'" class="mobile-actions">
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
          <NativeActionButton class="mobile-primary" type="submit" :disabled="saving">{{ edit.type === 'extra' ? '提交额外工时' : '提交异议' }}</NativeActionButton>
        </NativeForm>
      </view>
      <view v-if="total > 20" class="mobile-actions">
        <NativeActionButton class="mobile-choice" :disabled="page <= 1" @click="page--; load()">上一页</NativeActionButton>
        <NativeActionButton class="mobile-choice" :disabled="page * 20 >= total" @click="page++; load()">下一页</NativeActionButton>
      </view>
    </main>
  </view>
</template>
