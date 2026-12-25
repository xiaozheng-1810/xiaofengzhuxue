<script setup lang="ts">
import { onShow } from '@dcloudio/uni-app'
import { ApiError, currentUser, errorMessage, isDemoMode, signIn } from '@xiaofeng/api'
import { getEmployerDashboard, getStudentDashboard, todoLabels, type EmployerDashboard,
  type StudentDashboard, type Todo } from '@xiaofeng/api/dashboard'
import { timeLabel } from '@xiaofeng/api/recruitment'
import { ref } from 'vue'
import beeAssistant from '../../../../shared/brand/bee-assistant.webp'
import StudentNav from '../../components/StudentNav.vue'
import { NativeActionButton } from '../../components/nativeControls'

const student = ref<StudentDashboard>()
const demo = isDemoMode()
async function switchRole() {
  if (loading.value) return
  loading.value = true
  try {
    await signIn(student.value ? 'employer' : 'student', '123456')
    uni.reLaunch({ url: '/pages/dashboard/index' })
  } catch (failure) { error.value = errorMessage(failure) }
  finally { loading.value = false }
}
const employer = ref<EmployerDashboard>()
const loading = ref(false)
const error = ref('')
const headerTop = ref(26)
// #ifdef MP-WEIXIN
headerTop.value = uni.getMenuButtonBoundingClientRect().bottom + 16
// #endif

async function load() {
  if (loading.value) return
  loading.value = true
  error.value = ''
  student.value = undefined
  employer.value = undefined
  try {
    const { data: actor } = await currentUser()
    if (actor.roles.includes('STUDENT')) student.value = (await getStudentDashboard()).data
    else if (actor.roles.includes('EMPLOYER')) employer.value = (await getEmployerDashboard()).data
    else error.value = '请使用学生或用工方账号访问手机端'
  } catch (failure) {
    if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') {
      uni.reLaunch({ url: '/pages/login/index' })
    } else if (failure instanceof ApiError && failure.code === 'QUALIFICATION_REQUIRED') {
      uni.redirectTo({ url: '/pages/qualification/index' })
    } else error.value = errorMessage(failure)
  } finally {
    loading.value = false
  }
}

function todoPath(type: Todo['type']) {
  if (student.value) {
    if (type === 'WORK_HOURS_CONFIRM') return '/pages/work-hours/index?status=PENDING_STUDENT'
    return '/pages/my-shifts/index?todo=' + type
  }
  if (type === 'WORK_HOURS_AUDIT') return '/pages/employer-work-hours/index?status=PENDING_UNIT'
  if (type === 'OVERTIME') return '/pages/employer-work-hours/index?status=OVERTIME'
  if (type === 'APPEAL_UNIT_REVIEW') return '/pages/settlements/index?appealStatus=PENDING_UNIT'
  return '/pages/employer-shifts/index?todo=' + type
}

onShow(load)
</script>

<template>
  <view class="dashboard-page">
    <view class="dashboard-hero" :style="{ paddingTop: headerTop + 'px' }">
      <view class="hero-inner">
        <view class="hero-heading">
          <view class="hero-copy">
            <text class="hero-brand">小蜂助学 <text class="brand-dot">✦</text> 校园勤工助学</text>
            <text class="hero-title">{{ employer ? '现场工作台' : '你好，欢迎回来' }}</text>
            <text class="hero-subtitle">{{ employer ? '今天也让每一份工作井井有条' : '每一份努力，都值得被看见' }}</text>
          </view>
          <navigator class="bee-entry" url="/pages/help/index" aria-label="打开小蜂助手">
            <image class="bee-image" :src="beeAssistant" mode="aspectFit" />
            <text class="bee-label">问问小蜂 <text class="bee-arrow">›</text></text>
          </navigator>
        </view>
        <view class="hero-bottom">
          <text class="hero-role">{{ employer ? '用工方工作台' : '学生工作台' }}</text>
          <NativeActionButton v-if="demo && (student || employer)" class="role-switch" :disabled="loading" @click="switchRole">
            切换{{ student ? '用工方' : '学生' }} <text class="switch-arrow">↗</text>
          </NativeActionButton>
        </view>
      </view>
    </view>
    <StudentNav v-if="student" />
    <view class="dashboard-content">
      <view v-if="loading" class="state-card"><text>正在读取工作台…</text></view>
      <view v-if="error" class="state-card">
        <text class="state-error">{{ error }}</text>
        <NativeActionButton class="retry-button" @click="load">重试</NativeActionButton>
      </view>
      <template v-if="student || employer">
        <view class="section-heading">
          <view><text class="section-eyebrow">TODAY</text><text class="section-title">今日概览</text></view>
          <text class="today-date">{{ student?.today ?? employer?.today }}</text>
        </view>
        <view class="shift-card">
          <view class="card-heading">
            <view class="card-title-group"><view class="card-symbol">{{ employer ? '班' : '勤' }}</view><view><text class="card-title">今日班次</text><text class="card-subtitle">{{ employer ? '查看现场安排与岗位空缺' : '查看你的工作安排' }}</text></view></view>
            <text class="card-chip">{{ (student?.shifts.length ?? employer?.shifts.length ?? 0) }} 个班次</text>
          </view>
          <view v-if="employer" class="employer-summary">
            <view class="summary-item"><text class="summary-number">{{ employer.vacancyCount }}</text><text class="summary-label">空缺人数</text></view>
            <view class="summary-divider"></view>
            <view class="summary-item"><text class="summary-number">{{ employer.activePostCount }}</text><text class="summary-label">在招岗位</text></view>
          </view>
          <view v-if="!(student?.shifts.length ?? employer?.shifts.length)" class="empty-shifts">
            <text class="empty-title">今天暂无班次</text>
            <text class="empty-desc">{{ student ? '先看看有没有适合你的校园岗位吧' : '有新的班次安排时会显示在这里' }}</text>
          </view>
          <navigator v-for="item in student?.shifts" :key="item.application.applicationId" class="shift-row"
            :url="'/pages/my-shifts/index?shiftId=' + item.shift.shiftId + '&applicationId=' + item.application.applicationId">
            <view class="shift-row-inner"><view class="shift-row-main"><text class="shift-name">{{ item.postTitle }}</text><text class="shift-detail">{{ timeLabel(item.shift.startAt) }} 至 {{ timeLabel(item.shift.endAt) }}</text><text class="shift-detail">{{ item.location.name }}</text></view><text class="row-arrow">›</text></view>
          </navigator>
          <navigator v-for="item in employer?.shifts" :key="item.shiftId" class="shift-row"
            :url="'/pages/employer-shifts/index?shiftId=' + item.shiftId">
            <view class="shift-row-inner"><view class="shift-row-main"><text class="shift-name">{{ timeLabel(item.startAt) }} 至 {{ timeLabel(item.endAt) }}</text><text class="shift-detail">{{ item.status === 'OPEN' ? '空缺 ' + item.remainingSeats + ' 人' : item.status === 'ENDED' ? '已结束' : '已取消' }}</text></view><text class="row-arrow">›</text></view>
          </navigator>
          <navigator v-if="student" class="scan-button" url="/pages/camera/index?mode=attendance"><text class="scan-icon">▣</text> 扫码考勤 <text class="scan-arrow">›</text></navigator>
          <navigator v-else class="outline-button" url="/pages/employer-shifts/index">查看全部班次 <text>›</text></navigator>
        </view>
        <view class="section-heading tasks-heading"><view><text class="section-eyebrow">TO DO</text><text class="section-title">待办事项</text></view><text class="section-note">及时处理，不错过重要消息</text></view>
        <view class="todo-card">
          <navigator v-for="item in (student?.todos ?? employer?.todos ?? [])" :key="item.type" class="todo-row" :url="todoPath(item.type)">
            <view class="todo-row-inner"><view class="todo-icon">待</view><text class="todo-name">{{ todoLabels[item.type] }}</text><text class="todo-count">{{ item.count }}</text><text class="row-arrow">›</text></view>
          </navigator>
          <navigator class="todo-row" url="/pages/messages/index?unread=true"><view class="todo-row-inner"><view class="todo-icon message-icon">信</view><text class="todo-name">未读消息</text><text class="todo-count">{{ student?.unreadMessages ?? employer?.unreadMessages }}</text><text class="row-arrow">›</text></view></navigator>
        </view>
        <view class="section-heading shortcuts-heading"><view><text class="section-eyebrow">QUICK ACCESS</text><text class="section-title">常用功能</text></view></view>
        <view class="quick-grid">
          <navigator v-if="student" class="quick-item" url="/pages/settlements/index"><view class="quick-item-inner"><view class="quick-icon">¥</view><text class="quick-label">个人结算</text><text class="quick-arrow">›</text></view></navigator>
          <navigator v-if="student" class="quick-item" url="/pages/attendance/index"><view class="quick-item-inner"><view class="quick-icon yellow-icon">✓</view><text class="quick-label">我的考勤</text><text class="quick-arrow">›</text></view></navigator>
          <navigator v-if="employer" class="quick-item" url="/pages/employer-work-hours/index"><view class="quick-item-inner"><view class="quick-icon">✓</view><text class="quick-label">工时审核</text><text class="quick-arrow">›</text></view></navigator>
          <navigator v-if="employer" class="quick-item" url="/pages/qualification/index"><view class="quick-item-inner"><view class="quick-icon yellow-icon">人</view><text class="quick-label">单位与账号</text><text class="quick-arrow">›</text></view></navigator>
        </view>
      </template>
    </view>
  </view>
</template>

<style scoped>
.dashboard-page { min-height: 100vh; background: #f4f7f3; color: #173d38; }
.dashboard-hero { box-sizing: border-box; background: #174c42; color: #fff; padding-left: 20px; padding-right: 20px; padding-bottom: 22px; }
.hero-inner { max-width: 450px; margin: 0 auto; }
.hero-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; min-width: 0; }
.hero-copy { flex: 1; min-width: 0; }
.hero-brand { display: block; color: #c0d7ca; font-size: 11px; letter-spacing: .06em; white-space: nowrap; }
.brand-dot { color: #f1c65f; margin: 0 3px; }
.hero-title { display: block; margin-top: 10px; color: #fff; font-size: 25px; font-weight: 700; line-height: 1.25; white-space: nowrap; }
.hero-subtitle { display: block; margin-top: 7px; color: #d2e4d8; font-size: 12px; }
.bee-entry { flex: none; width: 96px; text-align: center; }
.bee-image { display: block; width: 88px; height: 80px; margin: 0 auto; }
.bee-label { display: block; color: #f6e3a6; font-size: 11px; font-weight: 600; }
.bee-arrow { font-size: 15px; }
.hero-bottom { display: flex; align-items: center; justify-content: space-between; margin-top: 16px; padding-top: 12px; border-top: 1px solid rgba(255,255,255,.15); }
.hero-role { color: #d0e2d5; font-size: 12px; }
.role-switch { min-height: 32px; margin: 0; padding: 4px 11px; border: 1px solid rgba(255,255,255,.30); border-radius: 18px; background: #245e50; color: #fff; font-size: 12px; line-height: 22px; }
.switch-arrow { color: #f4ce77; }
.dashboard-content { box-sizing: border-box; max-width: 490px; margin: 0 auto; padding: 21px 16px calc(110px + env(safe-area-inset-bottom)); }
.state-card { padding: 16px; border-radius: 14px; background: #fff; color: #607972; font-size: 14px; }
.state-error { display: block; color: #a72525; }
.retry-button { color: #12655f; }
.section-heading { display: flex; justify-content: space-between; align-items: flex-end; gap: 8px; margin: 0 2px 12px; }
.section-eyebrow { display: block; color: #72968a; font-size: 10px; font-weight: 700; letter-spacing: .14em; line-height: 1.2; }
.section-title { display: block; margin-top: 3px; color: #173d38; font-size: 19px; font-weight: 700; line-height: 1.3; }
.today-date, .section-note { color: #7e938b; font-size: 11px; }
.shift-card, .todo-card { overflow: hidden; border: 1px solid #e7eee8; border-radius: 16px; background: #fff; box-shadow: 0 5px 20px rgba(30,72,53,.04); }
.shift-card { padding: 17px; }
.card-heading { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.card-title-group { display: flex; align-items: center; gap: 10px; min-width: 0; }
.card-symbol, .todo-icon, .quick-icon { display: flex; flex: none; align-items: center; justify-content: center; background: #e8f4ec; color: #147467; font-weight: 700; }
.card-symbol { width: 40px; height: 40px; border-radius: 12px; font-size: 15px; }
.card-title { display: block; font-size: 15px; font-weight: 700; }
.card-subtitle { display: block; margin-top: 2px; color: #869990; font-size: 11px; }
.card-chip { flex: none; padding: 4px 8px; border-radius: 20px; background: #f2f7f3; color: #648477; font-size: 10px; }
.empty-shifts { margin: 17px 0 14px; padding: 15px 14px; border-radius: 10px; background: #f8faf7; }
.empty-title, .empty-desc { display: block; }
.empty-title { color: #49675c; font-size: 13px; font-weight: 600; }
.empty-desc { margin-top: 4px; color: #91a39a; font-size: 11px; }
.scan-button, .outline-button { display: flex; align-items: center; justify-content: center; box-sizing: border-box; min-height: 45px; border-radius: 10px; font-size: 14px; font-weight: 600; }
.scan-button { background: #176a5b; color: #fff; }
.scan-icon { margin-right: 8px; color: #dcf0b7; font-size: 17px; }
.scan-arrow { margin-left: 8px; font-size: 20px; line-height: 1; }
.outline-button { margin-top: 14px; border: 1px solid #d5e7da; color: #176a5b; }
.outline-button text { margin-left: 6px; }
.shift-row { display: block; padding: 15px 0; border-bottom: 1px solid #edf2ed; }
.shift-row-inner { display: flex; align-items: center; gap: 8px; }
.shift-row-main { flex: 1; min-width: 0; }
.shift-name, .shift-detail { display: block; }
.shift-name { color: #254c40; font-size: 13px; font-weight: 700; }
.shift-detail { margin-top: 4px; color: #83958a; font-size: 11px; }
.employer-summary { display: flex; align-items: center; margin-top: 16px; padding: 13px 14px; border-radius: 10px; background: #f6f9f5; }
.summary-item { display: flex; flex: 1; align-items: baseline; gap: 7px; }
.summary-number { color: #176a5b; font-size: 21px; font-weight: 700; line-height: 1; }
.summary-label { color: #7d9287; font-size: 11px; }
.summary-divider { width: 1px; height: 24px; margin-right: 18px; background: #dce9de; }
.tasks-heading, .shortcuts-heading { margin-top: 23px; }
.todo-row { display: block; margin: 0 16px; border-bottom: 1px solid #eef3ee; }
.todo-row-inner { display: flex; align-items: center; gap: 10px; min-height: 60px; }
.todo-row:last-child { border-bottom: 0; }
.todo-icon { width: 32px; height: 32px; border-radius: 10px; font-size: 12px; }
.message-icon, .yellow-icon { background: #fff4d8; color: #a97613; }
.todo-name { flex: 1; color: #34574b; font-size: 13px; }
.todo-count { min-width: 21px; padding: 2px 5px; border-radius: 10px; background: #edf6ee; color: #247764; font-size: 11px; text-align: center; }
.row-arrow, .quick-arrow { color: #a4b7aa; font-size: 21px; line-height: 1; }
.quick-grid { display: flex; gap: 10px; }
.quick-item { display: block; flex: 1; min-width: 0; padding: 12px; border: 1px solid #e7eee8; border-radius: 13px; background: #fff; }
.quick-item-inner { display: flex; align-items: center; gap: 8px; min-width: 0; }
.quick-icon { width: 34px; height: 34px; border-radius: 10px; font-size: 15px; }
.quick-label { flex: 1; min-width: 0; color: #36594c; font-size: 12px; font-weight: 600; }
.quick-arrow { font-size: 18px; }
@media (max-width: 340px) { .hero-title { font-size: 22px; } .bee-entry { width: 80px; } .bee-image { width: 76px; height: 70px; } .section-note { display: none; } }
</style>
