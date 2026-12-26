<script setup lang="ts">
import { ApiError, errorMessage, isDemoMode } from '@xiaofeng/api'
import { addMakeup, attendanceLabels, myAttendance, myAttendanceDetail, type Action, type Attendance } from '@xiaofeng/api/attendance'
import { beijingInput, chinaTime, timeLabel } from '@xiaofeng/api/recruitment'
import { reactive, ref } from 'vue'
import StudentNav from '../../components/StudentNav.vue'
import { useH5PageQuery } from '../../components/useH5PageQuery'
import { NativeActionButton, NativeForm, NativeTextInput } from '../../components/nativeControls'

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

async function load() {
  loading.value = true
  error.value = ''
  try {
    if (focused.value) {
      items.value = [(await myAttendanceDetail(focused.value)).data]
      total.value = 1
      return
    }
    const { data } = await myAttendance(page.value)
    items.value = data.items
    total.value = data.total
  } catch (failure) {
    if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') uni.reLaunch({url:'/pages/login/index'})
    else if (failure instanceof ApiError && failure.code === 'QUALIFICATION_REQUIRED') uni.redirectTo({url:'/pages/qualification/index'})
    error.value = errorMessage(failure)
  } finally { loading.value = false }
}

function canMakeup(item: Attendance, action: Action) {
  const time = Date.now()
  return ['PENDING','PARTIAL','NEEDS_REVIEW'].includes(item.status)
    && time >= Date.parse(item.endAt) && time < Date.parse(item.makeupDeadlineAt)
    && (action === 'CHECK_IN' ? !item.effectiveCheckInAt : !item.effectiveCheckOutAt)
    && !item.makeupRequests.some(row => row.action === action && row.status === 'PENDING')
}

function edit(item: Attendance, action: Action) {
  editing.value = item.assignmentId
  Object.assign(form, { action, occurredAt:isDemoMode() ? beijingInput(item.endAt).slice(0,16) : '', reason:'' })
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

useH5PageQuery('/pages/attendance/index', query => { focused.value = query.assignmentId ?? '' }, load)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header"><h1 class="mobile-title">考勤</h1></view><StudentNav />
    <main class="mobile-content">
      <navigator class="mobile-primary mobile-stack" url="/pages/camera/index?mode=attendance">扫码考勤</navigator>
      <NativeActionButton v-if="focused" class="mobile-link mobile-stack" @click="focused = ''; load()">查看全部考勤</NativeActionButton>
      <p v-if="loading" role="status">正在读取考勤</p>
      <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
      <NativeActionButton v-if="error" class="mobile-link" @click="load">重试</NativeActionButton>
      <p v-if="feedback" role="status">{{ feedback }}</p>
      <p v-if="!loading && !error && !items.length" role="status">暂无考勤记录</p>
      <view v-for="item in items" :key="item.assignmentId" class="mobile-card mobile-stack">
        <h2 class="mobile-card-title">{{ timeLabel(item.startAt) }} 至 {{ timeLabel(item.endAt) }}</h2>
        <p class="mobile-status">{{ attendanceLabels[item.status] }}</p>
        <p v-if="item.flags.length">{{ item.flags.map(flag => attendanceLabels[flag]).join(' · ') }}</p>
        <p>签到 {{ item.checkInAt ? timeLabel(item.checkInAt) : '—' }} · 签退 {{ item.checkOutAt ? timeLabel(item.checkOutAt) : '—' }}</p>
        <p>核实时间 {{ item.effectiveCheckInAt ? timeLabel(item.effectiveCheckInAt) : '—' }} 至 {{ item.effectiveCheckOutAt ? timeLabel(item.effectiveCheckOutAt) : '—' }}</p>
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
