<script setup lang="ts">
// #ifdef H5
import WebSelect from '../../components/WebSelect.vue'
// #endif

import { useH5PageQuery } from '../../components/useH5PageQuery'
import { ApiError, currentUser, errorMessage, type DictionaryItem, type SessionUser } from '@xiaofeng/api'
import { applyToShifts, chinaTime, getCategories, getMyShifts, getPublicLocations, getPublicPost, getPublicPosts, joinWaitlist, timeLabel,
  type Location, type PublicPost, type Shift, type Subsidy } from '@xiaofeng/api/recruitment'
import { computed, ref } from 'vue'
import StudentNav from '../../components/StudentNav.vue'
import { NativeActionButton, NativeForm, NativeTextInput } from '../../components/nativeControls'

const actor = ref<SessionUser>()
const items = ref<PublicPost[]>([])
const categories = ref<DictionaryItem[]>([])
const locations = ref<Location[]>([])
const selected = ref<PublicPost>()
const selectedIds = ref<string[]>([])
const keyword = ref('')
const category = ref('')
const locationId = ref('')
const from = ref('')
const to = ref('')
const note = ref('')
const loading = ref(false)
const sending = ref(false)
const error = ref('')
const messages = ref<string[]>([])
const submitted = ref<Record<string, string>>({})
const available = computed(() => selected.value?.shifts.filter(row => row.admission !== 'CLOSED' && !submitted.value[row.shiftId]) ?? [])
const progress = computed(() => Object.values(submitted.value).some(value => value !== '已录用') ? 'APPLYING' : 'ASSIGNED')
const page = ref(1)
const total = ref(0)
const filtersOpen = ref(false)
let sequence = 0

async function load() {
  const current = ++sequence
  loading.value = true
  error.value = ''
  try {
    if (from.value && to.value && from.value >= to.value) {
      error.value = '结束时间须晚于开始时间'
      return
    }
    const { data } = await getPublicPosts({ keyword: keyword.value.trim(), categoryId: category.value,
      locationId: locationId.value, from: chinaTime(from.value), to: chinaTime(to.value), page: page.value })
    if (current === sequence) { items.value = data.items; total.value = data.total }
  } catch (failure) {
    if (current === sequence) { items.value = []; error.value = errorMessage(failure) }
  } finally { if (current === sequence) loading.value = false }
}

async function begin() {
  const version = ++sequence
  actor.value = undefined
  loading.value = true
  try {
    const { data } = await currentUser()
    if (version === sequence) actor.value = data
  }
  catch (failure) { if (!(failure instanceof ApiError && failure.code === 'UNAUTHENTICATED')) error.value = errorMessage(failure) }
  if (version !== sequence) return
  if (openId.value) { await open(openId.value); return }
  try {
    const [categoryOptions, locationOptions] = await Promise.all([getCategories(), getPublicLocations()])
    if (version !== sequence) return
    categories.value = categoryOptions.data
    locations.value = locationOptions.data
  } catch (failure) { error.value = errorMessage(failure) }
  if (version === sequence) await load()
}

function subsidyRule(subsidy: Subsidy) {
  if (subsidy.condition === 'FULL_SHIFT') return '完成整班'
  if (subsidy.condition === 'HAS_APPROVED_MINUTES') return '有核定工时'
  return '核定工时达到 ' + subsidy.thresholdMinutes + ' 分钟'
}

async function myProgress(view: 'APPLYING' | 'ASSIGNED', postId: string, version: number) {
  const states: Record<string, string> = {}
  for (let page = 1; version === sequence; page++) {
    const { data } = await getMyShifts({ view, page, pageSize: 100 })
    for (const row of data.items) {
      if (row.shift.postId !== postId) continue
      if (row.application.status === 'PENDING') states[row.shift.shiftId] = '已报名，等待筛选'
      if (row.application.status === 'WAITLISTED') states[row.shift.shiftId] = '已登记候补'
      if (row.assignment?.status === 'ACTIVE') states[row.shift.shiftId] = '已录用'
    }
    if (data.page * data.pageSize >= data.total || !data.items.length) break
  }
  return states
}

async function open(postId: string) {
  const version = ++sequence
  error.value = ''
  messages.value = []
  selectedIds.value = []
  submitted.value = {}
  note.value = ''
  selected.value = undefined
  loading.value = true
  try {
    const { data } = await getPublicPost(postId)
    if (version !== sequence) return
    selected.value = data
    if (actor.value?.qualificationStatus === 'APPROVED' && actor.value.permissions.includes('student.recruitment')) {
      const [applying, assigned] = await Promise.all([myProgress('APPLYING', postId, version), myProgress('ASSIGNED', postId, version)])
      if (version === sequence) submitted.value = { ...applying, ...assigned }
    }
  }
  catch (failure) { if (version === sequence) error.value = errorMessage(failure) }
  finally { if (version === sequence) loading.value = false }
}

function showPost(id: string) {
  uni.navigateTo({ url: '/pages/jobs/index?postId=' + encodeURIComponent(id) })
}

function back() {
  const pages = getCurrentPages()
  if (pages[pages.length - 2]?.route === 'pages/jobs/index') uni.navigateBack()
  else uni.redirectTo({ url: '/pages/jobs/index' })
}

function toggle(item: Shift) {
  if (selectedIds.value.includes(item.shiftId)) selectedIds.value = selectedIds.value.filter(id => id !== item.shiftId)
  else selectedIds.value = [...selectedIds.value, item.shiftId]
}

function canApply() {
  if (!actor.value) { uni.navigateTo({url:'/pages/login/index'}); return false }
  if (!actor.value.roles.includes('STUDENT')) { error.value = '仅学生账号可以报名'; return false }
  if (actor.value.qualificationStatus !== 'APPROVED') { uni.navigateTo({url:'/pages/qualification/index'}); return false }
  if (!actor.value.permissions.includes('student.recruitment')) { error.value = '当前账号没有报名权限'; return false }
  return true
}

async function apply() {
  if (!selected.value || !selectedIds.value.length || sending.value || !canApply()) return
  sending.value = true
  error.value = ''
  try {
    const { data } = await applyToShifts(selected.value.postId, selectedIds.value, note.value.trim() || undefined)
    messages.value = data.map(item => {
      if (item.code === 'OK') submitted.value[item.key] = '已报名，等待筛选'
      const shift = selected.value?.shifts.find(row => row.shiftId === item.key)
      return (shift ? timeLabel(shift.startAt) : '班次 ' + item.key) + ' · ' + (item.code === 'OK' ? '报名已提交' : item.message)
    })
    selectedIds.value = selectedIds.value.filter(id => data.every(item => item.key !== id || item.code !== 'OK'))
  } catch (failure) { error.value = errorMessage(failure) }
  finally { sending.value = false }
}

async function waitlist(item: Shift) {
  if (sending.value || !canApply()) return
  sending.value = true
  error.value = ''
  try {
    await joinWaitlist(item.shiftId, note.value.trim() || undefined)
    submitted.value[item.shiftId] = '已登记候补'
    messages.value = [timeLabel(item.startAt) + ' · 已登记候补']
  } catch (failure) { error.value = errorMessage(failure) }
  finally { sending.value = false }
}

const openId = ref('')
useH5PageQuery('/pages/jobs/index', query => {
  openId.value = query.postId ?? ''
  selected.value = undefined
}, begin)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header">
      <h1 class="mobile-title">{{ selected ? '岗位详情' : '岗位大厅' }}</h1>
    </view>
    <StudentNav v-if="actor?.roles.includes('STUDENT')" />
    <main class="mobile-content">
      <NativeActionButton v-if="openId" class="mobile-link" :disabled="sending" @click="back">返回岗位列表</NativeActionButton>
      <navigator v-else-if="!actor" class="mobile-link mobile-stack" url="/pages/login/index" open-type="redirect">返回登录</navigator>
      <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
      <p v-if="loading" role="status">正在读取岗位</p>
      <template v-if="selected">
        <view class="mobile-card mobile-stack">
          <h2 class="mobile-card-title">{{ selected.title }}</h2>
          <p>{{ selected.unitName }} · {{ selected.location.name }}</p>
          <p>{{ selected.location.address }}</p>
          <p><strong>{{ selected.hourlyRate }} 元/小时</strong></p>
          <p>{{ selected.description }}</p>
          <p v-if="selected.eligibility">报名资格 {{ selected.eligibility }}</p>
          <p v-if="selected.hardshipPriority" class="mobile-hint">符合条件的困难学生优先录用</p>
          <p v-if="selected.subsidy">每班补贴 {{ selected.subsidy.amount }} 元 · {{ subsidyRule(selected.subsidy) }}</p>
        </view>
        <view v-for="item in selected.shifts" :key="item.shiftId" class="mobile-card mobile-stack">
          <h3 class="mobile-card-subtitle">{{ timeLabel(item.startAt) }} 至 {{ timeLabel(item.endAt) }}</h3>
          <p class="mobile-hint">截止 {{ timeLabel(item.applicationDeadlineAt) }} · 名额 {{ item.capacity }} · 空缺 {{ item.remainingSeats }}</p>
          <p v-if="submitted[item.shiftId]" class="mobile-status">{{ submitted[item.shiftId] }}</p>
          <NativeActionButton v-else-if="item.admission === 'APPLY'" class="mobile-choice" :disabled="sending || loading"
            :class="{ chosen: selectedIds.includes(item.shiftId) }" :aria-pressed="selectedIds.includes(item.shiftId)" @click="toggle(item)">
            {{ selectedIds.includes(item.shiftId) ? '已选中' : '选择该班次' }}
          </NativeActionButton>
          <NativeActionButton v-else-if="item.admission === 'WAITLIST'" class="mobile-choice" :disabled="sending || loading" @click="waitlist(item)">登记候补</NativeActionButton>
          <p v-else class="mobile-hint">报名已关闭</p>
        </view>
        <p v-if="!selected.shifts.length" role="status">当前没有开放报名的班次</p>
        <view v-if="selected.shifts.length" class="mobile-card mobile-stack">
          <template v-if="available.length">
            <p v-if="actor?.roles.includes('STUDENT')">报名人 {{ actor.displayName }} · 已选 {{ selectedIds.length }} 个班次</p>
            <p v-else class="mobile-hint">请使用已通过在校认证的学生账号报名。</p>
            <view class="mobile-field"><text>备注（选填）</text><NativeTextInput v-model="note" aria-label="报名备注" class="mobile-input" maxlength="1000" /></view>
            <NativeActionButton v-if="available.some(row => row.admission === 'APPLY')" class="mobile-primary" :disabled="sending || !selectedIds.length" @click="apply">{{ sending ? '正在提交' : '提交所选班次报名' }}</NativeActionButton>
          </template>
          <p v-for="message in messages" :key="message" role="status">{{ message }}</p>
          <navigator v-if="Object.keys(submitted).length" class="mobile-link" :url="'/pages/my-shifts/index?view=' + progress">查看报名进度</navigator>
        </view>
      </template>
      <template v-else-if="!openId">
        <!-- #ifdef H5 -->
        <image src="/static/v2/campus.jpg" mode="aspectFill" class="jobs-cover mobile-stack" aria-hidden="true" />
        <!-- #endif -->
        <NativeForm class="mobile-card mobile-stack jobs-search" @submit.prevent="page = 1; load()">
          <view class="jobs-bar">
            <NativeTextInput v-model="keyword" aria-label="岗位关键词" placeholder="搜索岗位" class="mobile-input" maxlength="160" />
            <NativeActionButton class="mobile-primary" type="submit" :disabled="loading">查询岗位</NativeActionButton>
          </view>
          <view class="jobs-filters">
          <NativeActionButton class="filters-toggle" :aria-expanded="filtersOpen" @click="filtersOpen = !filtersOpen">
            {{ filtersOpen ? '收起筛选' : '筛选类别、地点和时间' }} {{ filtersOpen ? '⌃' : '⌄' }}
          </NativeActionButton>
          <view v-if="filtersOpen">
          <view class="mobile-field"><text>岗位类别</text>
          <!-- #ifdef H5 -->
          <WebSelect v-model="category" aria-label="岗位类别" placeholder="全部类别" clearable :options="categories.map(item=>({value:item.itemId,label:item.name}))" />
          <!-- #endif -->
          <!-- #ifdef MP-WEIXIN -->
          <picker :range="['全部类别', ...categories.map(item => item.name)]" @change="category = Number($event.detail.value) ? categories[Number($event.detail.value) - 1]?.itemId || '' : ''"><view class="mobile-input">{{ categories.find(item => item.itemId === category)?.name || '全部类别' }}</view></picker>
          <!-- #endif -->
          </view>
          <view class="mobile-field"><text>地点</text>
          <!-- #ifdef H5 -->
          <WebSelect v-model="locationId" aria-label="地点" placeholder="全部地点" clearable :options="locations.map(item=>({value:item.locationId,label:item.name}))" />
          <!-- #endif -->
          <!-- #ifdef MP-WEIXIN -->
          <picker :range="['全部地点', ...locations.map(item => item.name)]" @change="locationId = Number($event.detail.value) ? locations[Number($event.detail.value) - 1]?.locationId || '' : ''"><view class="mobile-input">{{ locations.find(item => item.locationId === locationId)?.name || '全部地点' }}</view></picker>
          <!-- #endif -->
          </view>
          <view class="mobile-field"><text>开始日期与时间（北京时间）</text>
            <NativeTextInput v-model="from" type="datetime-local" aria-label="开始日期与时间" class="mobile-input" />
          </view>
          <view class="mobile-field"><text>结束日期与时间（北京时间）</text>
            <NativeTextInput v-model="to" type="datetime-local" aria-label="结束日期与时间" class="mobile-input" />
          </view>
          </view>
          </view>
        </NativeForm>
        <view v-for="item in items" :key="item.postId" class="mobile-card mobile-stack job-card">
          <h2 class="mobile-card-title">{{ item.title }}</h2>
          <p>{{ item.unitName }} · {{ item.location.name }}</p>
          <p><strong>{{ item.hourlyRate }} 元/小时</strong> · {{ item.shifts.length }} 个班次</p>
          <p v-if="item.shifts[0]" class="mobile-hint">最近开班 {{ timeLabel(item.shifts[0].startAt) }}</p>
          <NativeActionButton class="mobile-choice job-detail" @click="showPost(item.postId)">查看岗位详情</NativeActionButton>
        </view>
        <p v-if="!loading && !error && !items.length" role="status">暂无符合条件的岗位</p>
        <view v-if="total > 20" class="mobile-actions">
          <NativeActionButton class="mobile-choice" :disabled="page <= 1" @click="page--; load()">上一页</NativeActionButton>
          <NativeActionButton class="mobile-choice" :disabled="page * 20 >= total" @click="page++; load()">下一页</NativeActionButton>
        </view>
      </template>
    </main>
  </view>
</template>

<style scoped>
.jobs-cover { display: block; width: 100%; height: auto; aspect-ratio: 3 / 1; border-radius: 18px; }
.jobs-bar { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: 8px; }
.filters-toggle { display: block; min-height: 44px; padding: 8px 0; background: transparent; border: 0; color: #12655f; font-size: 14px; cursor: pointer; }
.job-card { position: relative; }
.job-detail::after { content: ''; position: absolute; inset: 0; }
.job-card .mobile-card-title { margin-bottom: 8px; }
.job-card p { color: #546b67; }
.job-card p:nth-of-type(2) { color: #12655f; font-weight: 700; }
</style>
