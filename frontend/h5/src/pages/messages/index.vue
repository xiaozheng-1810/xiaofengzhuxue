<script setup lang="ts">
import { onLoad, onShow } from '@dcloudio/uni-app'
import { ApiError, currentUser, errorMessage, listMessages, markMessageRead, type Message } from '@xiaofeng/api'
import { timeLabel } from '@xiaofeng/api/recruitment'
import { ref } from 'vue'
import StudentNav from '../../components/StudentNav.vue'
import { NativeActionButton } from '../../components/nativeControls'

const items = ref<Message[]>([])
const employer = ref(false)
const pending = ref(false)
const working = ref('')
const unread = ref(false)
const page = ref(1)
const total = ref(0)
const error = ref('')
let sequence = 0

async function load() {
  const version = ++sequence
  pending.value = true
  error.value = ''
  try {
    const [account, result] = await Promise.all([currentUser(), listMessages({ unread: unread.value ? true : undefined, page: page.value })])
    if (sequence !== version) return
    employer.value = account.data.roles.includes('EMPLOYER')
    items.value = result.data.items
    total.value = result.data.total
  } catch (failure) {
    if (sequence !== version) return
    if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') uni.reLaunch({ url: '/pages/login/index' })
    error.value = errorMessage(failure)
  } finally { if (sequence === version) pending.value = false }
}

function destination(target: NonNullable<Message['target']>) {
  const id = encodeURIComponent(target.id)
  if (target.type === 'QUALIFICATION') return '/pages/qualification/index'
  if (employer.value) {
    if (target.type === 'APPEAL') return '/pages/settlements/index?appealStatus=PENDING_UNIT&appealId=' + id
    if (target.type === 'WORK_HOURS') return '/pages/employer-work-hours/index?workHoursId=' + id
    return target.shiftId
      ? '/pages/employer-shifts/index?shiftId=' + encodeURIComponent(target.shiftId)
      : '/pages/employer-shifts/index'
  }
  if (target.type === 'WORK_HOURS') return '/pages/work-hours/index?workHoursId=' + id
  if (target.type === 'SETTLEMENT') return '/pages/settlements/index?statementId=' + id
  if (target.type === 'APPEAL') return '/pages/settlements/index?appealId=' + id
  if (target.type === 'ATTENDANCE') return '/pages/attendance/index?assignmentId=' + id
  if (target.shiftId && target.applicationId) {
    return '/pages/my-shifts/index?shiftId=' + encodeURIComponent(target.shiftId)
      + '&applicationId=' + encodeURIComponent(target.applicationId)
  }
  return ''
}

async function open(row: Message, follow: boolean) {
  if (working.value) return
  working.value = row.messageId
  error.value = ''
  try {
    const { data } = await markMessageRead(row.messageId)
    if (follow && data.target) {
      const url = destination(data.target)
      if (url) { uni.navigateTo({ url }); return }
    }
    await load()
  } catch (failure) { error.value = errorMessage(failure) }
  finally { working.value = '' }
}

onLoad(query => { unread.value = query?.unread === 'true' })
onShow(load)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header"><h1 class="mobile-title">消息</h1></view><StudentNav :employer="employer" />
    <main class="mobile-content">
      <view class="filter-tabs mobile-stack">
        <NativeActionButton class="mobile-choice" :class="{ chosen: !unread }" :aria-pressed="!unread"
          @click="unread = false; page = 1; load()">全部消息</NativeActionButton>
        <NativeActionButton class="mobile-choice" :class="{ chosen: unread }" :aria-pressed="unread"
          @click="unread = true; page = 1; load()">仅未读</NativeActionButton>
      </view>
      <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
      <NativeActionButton v-if="error" class="mobile-link" @click="load">重试</NativeActionButton>
      <p v-if="pending" role="status">正在读取消息</p>
      <p v-else-if="!items.length && !error" role="status">暂无消息</p>
      <view v-for="row in items" :key="row.messageId" class="mobile-card mobile-stack">
        <view class="record-head">
          <h2 class="mobile-card-title">{{ row.title }}</h2>
          <text v-if="!row.readAt" class="unread-label">未读</text>
        </view>
        <p>{{ row.summary }}</p>
        <view class="message-footer">
          <text class="mobile-hint">{{ timeLabel(row.createdAt) }}{{ row.readAt ? ' · 已读' : '' }}</text>
        <NativeActionButton v-if="row.target && destination(row.target)" class="mobile-choice" :disabled="!!working"
          @click="open(row,true)">查看事项</NativeActionButton>
        <NativeActionButton v-else-if="!row.readAt" class="mobile-choice" :disabled="!!working" @click="open(row,false)">标记已读</NativeActionButton>
        </view>
      </view>
      <view v-if="total > 20" class="mobile-actions">
        <NativeActionButton class="mobile-choice" :disabled="page <= 1" @click="page--; load()">上一页</NativeActionButton>
        <NativeActionButton class="mobile-choice" :disabled="page * 20 >= total" @click="page++; load()">下一页</NativeActionButton>
      </view>
      <navigator v-if="employer" class="mobile-link" open-type="redirect" url="/pages/employer-shifts/index">返回用工方班次</navigator>
    </main>
  </view>
</template>

<style scoped>
.unread-label { color:#814606; background:#fff2ca; padding:2px 9px; border-radius:12px; font-size:13px; flex:none }
.message-footer { display:flex; align-items:center; flex-wrap:wrap; gap:6px; justify-content:space-between; margin-top:10px }
.message-footer .mobile-choice { width:auto; padding:0 12px; font-size:14px }
</style>
