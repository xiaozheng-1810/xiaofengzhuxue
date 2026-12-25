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
  <view class="mobile-page">
    <view class="mobile-header dashboard-header">
      <view class="mobile-brand"><text>小蜂助学</text><h1>{{ employer ? '现场工作台' : '首页' }}</h1></view>
      <navigator url="/pages/help/index"><view class="help-link"><img :src="beeAssistant" alt="" width="56" height="56">小蜂</view></navigator>
    </view>
    <StudentNav v-if="student" />
    <main class="mobile-content">
      <p v-if="loading" role="status">正在读取工作台</p>
      <view v-if="error" class="mobile-card">
        <p class="mobile-error" role="alert">{{ error }}</p>
        <NativeActionButton class="mobile-choice" @click="load">重试</NativeActionButton>
      </view>
      <template v-if="student || employer">
        <view v-if="demo" class="mobile-actions mobile-stack">
          <NativeActionButton class="mobile-choice" :disabled="loading" @click="switchRole">
            切换到{{ student ? '用工方' : '学生' }}演示
          </NativeActionButton>
          <navigator v-if="student" class="mobile-link" url="/pages/settlements/index">个人结算</navigator>
          <navigator v-else class="mobile-link" url="/pages/employer-work-hours/index">工时审核</navigator>
          <navigator v-if="student" class="mobile-link" url="/pages/attendance/index">我的考勤</navigator>
        </view>
        <section class="mobile-card mobile-stack">
          <h2>今日班次</h2>
          <p class="mobile-hint">{{ student?.today ?? employer?.today }}</p>
          <p v-if="employer">空缺 {{ employer.vacancyCount }} 人 · 在招岗位 {{ employer.activePostCount }} 个</p>
          <navigator v-if="student" class="mobile-primary scan-link" url="/pages/camera/index?mode=attendance">扫码考勤</navigator>
          <p v-if="!(student?.shifts.length ?? employer?.shifts.length)" role="status">今天暂无班次</p>
          <navigator v-for="item in student?.shifts" :key="item.application.applicationId" class="dashboard-row"
            :url="'/pages/my-shifts/index?shiftId=' + item.shift.shiftId + '&applicationId=' + item.application.applicationId">
            <strong>{{ item.postTitle }}</strong>
            <text>{{ timeLabel(item.shift.startAt) }} 至 {{ timeLabel(item.shift.endAt) }}</text>
            <text>{{ item.location.name }}</text>
          </navigator>
          <navigator v-for="item in employer?.shifts" :key="item.shiftId" class="dashboard-row"
            :url="'/pages/employer-shifts/index?shiftId=' + item.shiftId">
            <strong>{{ timeLabel(item.startAt) }} 至 {{ timeLabel(item.endAt) }}</strong>
            <text>{{ item.status === 'OPEN' ? '空缺 ' + item.remainingSeats + ' 人' : item.status === 'ENDED' ? '已结束' : '已取消' }}</text>
          </navigator>
        </section>
        <section class="mobile-card mobile-stack">
          <h2>待办事项</h2>
          <navigator v-for="item in (student?.todos ?? employer?.todos ?? [])" :key="item.type" class="todo-link" :url="todoPath(item.type)">
            <view class="todo-label"><text>{{ todoLabels[item.type] }}</text><strong>{{ item.count }}</strong></view>
          </navigator>
          <navigator class="todo-link" url="/pages/messages/index?unread=true">
            <view class="todo-label"><text>未读消息</text><strong>{{ student?.unreadMessages ?? employer?.unreadMessages }}</strong></view>
          </navigator>
          <navigator v-if="employer" class="todo-link" url="/pages/employer-shifts/index">全部班次与现场考勤</navigator>
          <navigator v-if="employer" class="todo-link" url="/pages/qualification/index">单位资格与账号</navigator>
        </section>
      </template>
    </main>
  </view>
</template>

<style scoped>
.help-link { display:grid; justify-items:center; font-size:14px }
.dashboard-header { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.dashboard-header .mobile-brand { display: block; }
.dashboard-header h1 { margin-top: 8px; }
.dashboard-row { display: grid; gap: 4px; padding: 12px 0; border-bottom: 1px solid #d5dfda; color: #12655f; }
.scan-link { margin: 14px 0 10px; }
.todo-link { display: grid; align-items: center; min-height: 48px; border-bottom: 1px solid #d5dfda; color: #12655f; }
.todo-label { display: flex; align-items: center; justify-content: space-between; gap: 12px; min-height: 48px; }
.todo-label strong { padding: 2px 10px; border-radius: 14px; background: #e5f3eb; font-variant-numeric: tabular-nums; }
</style>
