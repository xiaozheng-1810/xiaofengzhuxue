<script setup lang="ts">
import { onLoad, onShow } from '@dcloudio/uni-app'
import { ApiError, currentUser, errorMessage, type DictionaryItem, type SessionUser } from '@xiaofeng/api'
import { applyToShifts, chinaTime, getCategories, getPublicLocations, getPublicPost, getPublicPosts, joinWaitlist, timeLabel,
  type Location, type PublicPost, type Shift, type Subsidy } from '@xiaofeng/api/recruitment'
import { ref } from 'vue'
import beeAssistant from '../../../../shared/brand/bee-assistant.webp'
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
  try { actor.value = (await currentUser()).data }
  catch (failure) { if (!(failure instanceof ApiError && failure.code === 'UNAUTHENTICATED')) error.value = errorMessage(failure) }
  try {
    const [categoryOptions, locationOptions] = await Promise.all([getCategories(), getPublicLocations()])
    categories.value = categoryOptions.data
    locations.value = locationOptions.data
  } catch (failure) { error.value = errorMessage(failure) }
  await load()
}

function subsidyRule(subsidy: Subsidy) {
  if (subsidy.condition === 'FULL_SHIFT') return '完成整班'
  if (subsidy.condition === 'HAS_APPROVED_MINUTES') return '有核定工时'
  return '核定工时达到 ' + subsidy.thresholdMinutes + ' 分钟'
}

async function open(postId: string) {
  error.value = ''
  messages.value = []
  selectedIds.value = []
  loading.value = true
  try { selected.value = (await getPublicPost(postId)).data }
  catch (failure) { error.value = errorMessage(failure) }
  finally { loading.value = false }
}

function toggle(item: Shift) {
  if (selectedIds.value.includes(item.shiftId)) selectedIds.value = selectedIds.value.filter(id => id !== item.shiftId)
  else selectedIds.value = [...selectedIds.value, item.shiftId]
}

function canApply() {
  if (!actor.value) { uni.navigateTo({url:'/pages/login/index'}); return false }
  if (actor.value.qualificationStatus !== 'APPROVED') { uni.navigateTo({url:'/pages/qualification/index'}); return false }
  return true
}

async function apply() {
  if (!selected.value || !selectedIds.value.length || sending.value || !canApply()) return
  sending.value = true
  error.value = ''
  try {
    const { data } = await applyToShifts(selected.value.postId, selectedIds.value, note.value.trim() || undefined)
    messages.value = data.map(item => {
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
    messages.value = [timeLabel(item.startAt) + ' · 已登记候补']
  } catch (failure) { error.value = errorMessage(failure) }
  finally { sending.value = false }
}

let openId = ''
onLoad(query => { openId = query?.postId ?? '' })
onShow(async () => {
  await begin()
  if (openId) { await open(openId); openId = '' }
})
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header jobs-header">
      <view><text class="jobs-brand">小蜂助学</text><h1 class="mobile-title">{{ selected ? '岗位详情' : '发现校园岗位' }}</h1><text v-if="!selected" class="jobs-intro">选择适合你的工作机会</text></view>
      <img :src="beeAssistant" class="jobs-mascot" alt="小蜂助手">
    </view>
    <StudentNav v-if="actor?.roles.includes('STUDENT')" />
    <main class="mobile-content">
      <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
      <p v-if="loading" role="status">正在读取岗位</p>
      <template v-if="selected">
        <NativeActionButton class="mobile-link" @click="selected = undefined">返回岗位列表</NativeActionButton>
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
          <NativeActionButton v-if="item.admission === 'APPLY'" class="mobile-choice"
            :class="{ chosen: selectedIds.includes(item.shiftId) }" :aria-pressed="selectedIds.includes(item.shiftId)" @click="toggle(item)">
            {{ selectedIds.includes(item.shiftId) ? '已选中' : '选择该班次' }}
          </NativeActionButton>
          <NativeActionButton v-else-if="item.admission === 'WAITLIST'" class="mobile-choice" :disabled="sending" @click="waitlist(item)">登记候补</NativeActionButton>
          <p v-else class="mobile-hint">报名已关闭</p>
        </view>
        <p v-if="!selected.shifts.length" role="status">当前没有开放报名的班次</p>
        <view v-if="selected.shifts.length" class="mobile-card mobile-stack">
          <view class="mobile-field"><text>备注（选填）</text><NativeTextInput v-model="note" aria-label="报名备注" class="mobile-input" maxlength="1000" /></view>
          <NativeActionButton class="mobile-primary" :disabled="sending || !selectedIds.length" @click="apply">提交所选班次报名</NativeActionButton>
          <p v-for="message in messages" :key="message" role="status">{{ message }}</p>
        </view>
      </template>
      <template v-else>
        <NativeForm class="mobile-card mobile-stack jobs-search" @submit.prevent="page = 1; load()">
          <h2 class="mobile-card-title">寻找岗位</h2>
          <view class="mobile-field"><text>岗位关键词</text><NativeTextInput v-model="keyword" aria-label="岗位关键词" class="mobile-input" maxlength="160" /></view>
          <view class="jobs-filters">
          <NativeActionButton class="filters-toggle" :aria-expanded="filtersOpen" @click="filtersOpen = !filtersOpen">
            {{ filtersOpen ? '收起筛选' : '筛选类别、地点和时间' }} {{ filtersOpen ? '⌃' : '⌄' }}
          </NativeActionButton>
          <view v-if="filtersOpen">
          <view class="mobile-field"><text>岗位类别</text>
          <!-- #ifdef H5 -->
          <select v-model="category" aria-label="岗位类别" class="mobile-input">
            <option value="">全部类别</option><option v-for="item in categories" :key="item.itemId" :value="item.itemId">{{ item.name }}</option>
          </select>
          <!-- #endif -->
          <!-- #ifdef MP-WEIXIN -->
          <picker :range="['全部类别', ...categories.map(item => item.name)]" @change="category = Number($event.detail.value) ? categories[Number($event.detail.value) - 1]?.itemId || '' : ''"><view class="mobile-input">{{ categories.find(item => item.itemId === category)?.name || '全部类别' }}</view></picker>
          <!-- #endif -->
          </view>
          <view class="mobile-field"><text>地点</text>
          <!-- #ifdef H5 -->
          <select v-model="locationId" aria-label="地点" class="mobile-input">
            <option value="">全部地点</option><option v-for="item in locations" :key="item.locationId" :value="item.locationId">{{ item.name }}</option>
          </select>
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
          <NativeActionButton class="mobile-primary" type="submit">查询岗位</NativeActionButton>
        </NativeForm>
        <view v-for="item in items" :key="item.postId" class="mobile-card mobile-stack job-card">
          <h2 class="mobile-card-title">{{ item.title }}</h2>
          <p>{{ item.unitName }} · {{ item.location.name }}</p>
          <p>{{ item.hourlyRate }} 元/小时</p>
          <NativeActionButton class="mobile-choice" @click="open(item.postId)">查看岗位详情</NativeActionButton>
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
.jobs-header { display: flex; align-items: center; justify-content: space-between; gap: 16px; }
.jobs-brand { font-size: 13px; color: #d9e9df; font-weight: 600; }
.jobs-header .mobile-title { margin-top: 7px; }
.jobs-intro { display: block; margin-top: 7px; color: #d9e9df; font-size: 13px; }
.jobs-mascot { width: 84px; height: 84px; object-fit: contain; flex: none; }
.jobs-search .mobile-card-title { margin-bottom: 16px; }
.jobs-filters { margin: 0 0 16px; }
.filters-toggle { display: block; padding: 8px 0; color: #12655f; font-size: 14px; cursor: pointer; }
.job-card .mobile-card-title { margin-bottom: 8px; }
.job-card p { color: #546b67; }
.job-card p:nth-of-type(2) { color: #12655f; font-weight: 700; }
</style>
