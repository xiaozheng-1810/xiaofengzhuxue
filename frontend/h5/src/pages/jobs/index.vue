<script setup lang="ts">
// #ifdef H5
import WebSelect from '../../components/WebSelect.vue'
// #endif

import { preferences } from '../../components/preferences'
import { useH5PageQuery } from '../../components/useH5PageQuery'
import { ApiError, currentUser, errorMessage, type DictionaryItem, type SessionUser } from '@xiaofeng/api'
import { applyToShifts, chinaTime, getCategories, getMyShifts, getPublicLocations, getPublicPost, getPublicPosts, joinWaitlist, shiftPeriod, timeLabel,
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
const applied = ref<string[]>([])
const hasInput = computed(() => !!(keyword.value || category.value || locationId.value || from.value || to.value))
let sequence = 0

async function search() {
  page.value = 1
  await load(true)
}

function resetSearch() {
  keyword.value = category.value = locationId.value = from.value = to.value = ''
  void search()
}

async function load(collapse = false) {
  const current = ++sequence
  loading.value = true
  error.value = ''
  try {
    if (from.value && to.value && from.value >= to.value) {
      items.value = []
      total.value = 0
      filtersOpen.value = true
      error.value = '结束时间须晚于开始时间'
      return
    }
    const conditions = [
      keyword.value.trim(),
      categories.value.find(row => row.itemId === category.value)?.name,
      locations.value.find(row => row.locationId === locationId.value)?.name,
      from.value && from.value.replace('T', ' ') + ' 起',
      to.value && to.value.replace('T', ' ') + ' 前',
    ].filter((value): value is string => !!value)
    const { data } = await getPublicPosts({ keyword: keyword.value.trim(), categoryId: category.value,
      locationId: locationId.value, from: chinaTime(from.value), to: chinaTime(to.value), page: page.value })
    if (current === sequence) {
      items.value = data.items
      total.value = data.total
      applied.value = conditions
      if (collapse) filtersOpen.value = false
    }
  } catch (failure) {
    if (current === sequence) { items.value = []; total.value = 0; error.value = errorMessage(failure) }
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
  <view class="mobile-page" :class="{ quiet: preferences.quiet }">
    <view class="mobile-header">
      <h1 class="mobile-title">{{ selected ? '岗位详情' : '岗位大厅' }}</h1>
    </view>
    <StudentNav v-if="actor?.roles.includes('STUDENT')" />
    <main class="mobile-content">
      <NativeActionButton v-if="openId" class="mobile-link" :disabled="sending" @click="back">返回岗位列表</NativeActionButton>
      <navigator v-else-if="!actor" class="mobile-link mobile-stack" url="/pages/login/index" open-type="redirect">返回登录</navigator>
      <p v-if="openId && error" class="mobile-error" role="alert">{{ error }}</p>
      <p v-if="openId && loading" role="status">正在读取岗位</p>
      <template v-if="selected">
        <view class="mobile-card mobile-stack">
          <h2 class="mobile-card-title">{{ selected.title }}</h2>
          <p>{{ selected.unitName }} · {{ selected.location.name }}</p>
          <p>{{ selected.location.address }}</p>
          <view class="mobile-value">{{ selected.hourlyRate }} 元/小时</view>
          <p>{{ selected.description }}</p>
          <p v-if="selected.eligibility">报名资格 {{ selected.eligibility }}</p>
          <p v-if="selected.hardshipPriority" class="mobile-hint">符合条件的困难学生优先录用</p>
          <p v-if="selected.subsidy">每班补贴 {{ selected.subsidy.amount }} 元 · {{ subsidyRule(selected.subsidy) }}</p>
        </view>
        <view v-for="item in selected.shifts" :key="item.shiftId" class="mobile-card mobile-stack shift-option"
          :class="{ picked: selectedIds.includes(item.shiftId) }">
          <h3 class="mobile-card-subtitle">{{ shiftPeriod(item.startAt, item.endAt) }}</h3>
          <p class="mobile-hint">截止 {{ timeLabel(item.applicationDeadlineAt) }} · 名额 {{ item.capacity }} · 空缺 {{ item.remainingSeats }}</p>
          <p v-if="submitted[item.shiftId]" class="mobile-status">{{ submitted[item.shiftId] }}</p>
          <NativeActionButton v-else-if="item.admission === 'APPLY'" class="mobile-choice" :disabled="sending || loading"
            :class="{ chosen: selectedIds.includes(item.shiftId) }" :aria-pressed="selectedIds.includes(item.shiftId)" @click="toggle(item)">
            {{ selectedIds.includes(item.shiftId) ? '已选中 · 取消选择' : '选择该班次' }}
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
        <NativeForm class="mobile-card mobile-stack jobs-search" @submit.prevent="search">
          <view class="jobs-bar">
            <NativeTextInput v-model="keyword" aria-label="岗位关键词" placeholder="搜索岗位名称" class="mobile-input" maxlength="160" />
            <NativeActionButton class="mobile-primary" type="submit" :disabled="loading">{{ loading ? '查询中' : '查询岗位' }}</NativeActionButton>
          </view>
          <view class="filter-heading">
            <NativeActionButton class="filters-toggle" :aria-expanded="filtersOpen" @click="filtersOpen = !filtersOpen">
              {{ filtersOpen ? '收起筛选' : '类别、地点和时间' }} <text class="caret" :class="{expanded: filtersOpen}">⌄</text>
            </NativeActionButton>
            <NativeActionButton v-if="hasInput || applied.length" class="filters-toggle" :disabled="loading" @click="resetSearch">重置</NativeActionButton>
          </view>
          <view v-if="filtersOpen" class="filter-body">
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
            <NativeActionButton class="mobile-primary" type="submit" :disabled="loading">应用筛选</NativeActionButton>
          </view>
          <view v-if="error" class="mobile-error" role="alert">{{ error }}</view>
        </NativeForm>
        <view v-if="!error" class="results-caption" role="status">
          <text>{{ loading ? '正在读取岗位…' : (applied.length ? '筛选结果' : '全部岗位') + ' · ' + total }}</text>
          <text v-if="!loading && applied.length" class="mobile-hint">{{ applied.join(' / ') }}</text>
        </view>
        <view v-for="item in loading ? [] : items" :key="item.postId" class="mobile-card mobile-stack job-card">
          <view class="job-heading">
            <h2 class="mobile-card-title">{{ item.title }}</h2>
            <view class="job-rate"><text>{{ item.hourlyRate }}</text> 元/小时</view>
          </view>
          <view class="job-meta">{{ item.unitName }} · {{ item.location.name }}</view>
          <view class="job-footer">
            <view>
              <view class="shift-count">{{ item.shifts.length }} 个班次</view>
              <view v-if="item.shifts[0]" class="mobile-hint">最近开班 {{ timeLabel(item.shifts[0].startAt) }}</view>
            </view>
            <text class="job-more" aria-hidden="true">查看详情 ›</text>
          </view>
          <navigator class="job-detail" :aria-label="'查看岗位详情 ' + item.title" :url="'/pages/jobs/index?postId=' + encodeURIComponent(item.postId)">
            <text class="detail-label">查看岗位详情 · {{ item.title }}</text>
          </navigator>
        </view>
        <view v-if="!loading && !error && !items.length" class="mobile-card empty-jobs" role="status">
          <view class="mobile-card-title">{{ applied.length ? '没有符合条件的岗位' : '暂时没有在招岗位' }}</view>
          <NativeActionButton v-if="applied.length" class="mobile-link" @click="resetSearch">清除筛选，查看全部岗位</NativeActionButton>
        </view>
        <view v-if="!loading && !error && total > 20" class="mobile-actions">
          <NativeActionButton class="mobile-choice" :disabled="page <= 1" @click="page--; load()">上一页</NativeActionButton>
          <NativeActionButton class="mobile-choice" :disabled="page * 20 >= total" @click="page++; load()">下一页</NativeActionButton>
        </view>
      </template>
    </main>
  </view>
</template>

<style scoped>
.jobs-search { padding-bottom:6px }
.jobs-bar { display:grid; align-items:center; grid-template-columns:minmax(0,1fr) auto; gap:8px }
.jobs-bar .mobile-primary { margin:0; padding-inline:14px }
.filter-heading, .job-heading, .job-footer, .results-caption {
  display:flex; align-items:center; justify-content:space-between; gap:10px;
}
.filter-heading { margin-top:4px }
.filters-toggle, .job-more {
  display:flex; align-items:center; min-height:44px; padding:0; margin:0;
  background:transparent; border:0; color:#145747; font-size:14px; cursor:pointer;
}
.caret { display:inline-block; margin-left:6px; line-height:1; transform:translateY(-2px) }
.caret.expanded { transform:rotate(180deg) }
.filter-body { padding:12px 0; border-top:1px solid #edf0ea }
.jobs-search .mobile-error { padding:6px 0 12px }
.results-caption { margin:18px 4px 12px; font-weight:700; flex-wrap:wrap; gap:4px }
.results-caption .mobile-hint { font-weight:400; overflow-wrap:anywhere }
.job-card { position:relative }
.job-heading { align-items:baseline; flex-wrap:wrap; gap:6px }
.job-heading .mobile-card-title { margin:0 }
.job-rate { color:#125747; font-size:13px; font-weight:600; white-space:nowrap }
.job-rate text,.job-rate uni-text { font:700 21px Arial; font-variant-numeric:tabular-nums }
.job-meta { color:#526860; margin:6px 0 14px; font-size:14px; overflow-wrap:anywhere }
.job-footer { border-top:1px solid #edf0ea; padding-top:10px; flex-wrap:wrap; gap:4px }
.shift-count { font-weight:600; font-size:14px }
.job-more { font-weight:700; flex:none }
.job-detail { position:absolute; inset:0; width:100%; height:100%; padding:0; margin:0; background:transparent; border:none; border-radius:20px; cursor:pointer }
.job-detail :deep(.navigator-wrap) { height:100%; border-radius:inherit }
.detail-label { position:absolute; width:1px; height:1px; overflow:hidden; clip-path:inset(50%) }
.job-card:active { background:#f2f8f3 }
.shift-option.picked { border-color:#217565; background:#f4faf6 }
.empty-jobs { text-align:center; padding:32px 12px }
@media (prefers-reduced-motion:no-preference) {
  .mobile-page:not(.quiet) .filter-body { animation:reveal .18s ease-out }
  .mobile-page:not(.quiet) .caret,.mobile-page:not(.quiet) .shift-option { transition:transform .18s ease,background-color .18s,border-color .18s }
  .mobile-page:not(.quiet) .job-card { transition:transform .15s ease,background-color .15s }
  .mobile-page:not(.quiet) .job-card:active { transform:scale(.985) }
}
@keyframes reveal { from { opacity:0; transform:translateY(-5px) } to { opacity:1; transform:none } }
</style>
