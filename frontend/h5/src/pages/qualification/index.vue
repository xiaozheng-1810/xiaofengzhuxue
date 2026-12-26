<script setup lang="ts">
import StudentNav from '../../components/StudentNav.vue'
import { onShow } from '@dcloudio/uni-app'
import { ApiError, downloadQualificationProof, errorMessage, myQualification, isDemoMode, request,
  qualificationLabels, signOut, type Qualification } from '@xiaofeng/api'
import { timeLabel } from '@xiaofeng/api/recruitment'
import { ref } from 'vue'
import { NativeActionButton } from '../../components/nativeControls'

const application = ref<Qualification>()
const loading = ref(true)
const loggingOut = ref(false)
const error = ref('')
const demo = isDemoMode()
async function simulate(decision: 'APPROVE' | 'RETURN') {
  if (!demo || loading.value) return
  loading.value = true
  try {
    await request('/demo/qualification', { method:'POST', json:{ decision } })
    await load()
  } catch (failure) { error.value = errorMessage(failure) }
  finally { loading.value = false }
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    application.value = (await myQualification()).data
  } catch (failure) {
    if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') {
      uni.reLaunch({ url: '/pages/login/index' })
      return
    }
    error.value = errorMessage(failure)
  } finally {
    loading.value = false
  }
}

async function download() {
  if (!application.value) return
  try {
    await downloadQualificationProof(application.value.applicationId)
  } catch (failure) {
    error.value = errorMessage(failure)
  }
}

async function logout() {
  if (loggingOut.value) return
  loggingOut.value = true
  try {
    await signOut()
    uni.reLaunch({ url: '/pages/login/index' })
  } catch (failure) {
    error.value = errorMessage(failure)
  } finally {
    loggingOut.value = false
  }
}

onShow(load)
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header"><h1 class="mobile-title">资格审核进度</h1></view>
    <StudentNav v-if="application?.type === 'STUDENT' && application.status === 'APPROVED'" />
    <main class="mobile-content">
      <view class="mobile-card">
        <p v-if="loading" role="status">正在读取申请</p>
        <p v-if="error" class="mobile-error" role="alert">{{ error }}</p>
        <NativeActionButton v-if="error" class="mobile-link" @click="load">重试</NativeActionButton>
        <template v-if="application">
          <h2 class="mobile-card-title">{{ application.student?.fullName ?? application.employer?.unitName }}</h2>
          <p class="mobile-status">{{ qualificationLabels[application.status] }}</p>
          <view v-if="demo && application.status === 'PENDING'" class="mobile-actions">
            <NativeActionButton class="mobile-choice" :disabled="loading" @click="simulate('RETURN')">模拟退回</NativeActionButton>
            <NativeActionButton class="mobile-choice" :disabled="loading" @click="simulate('APPROVE')">模拟审核通过</NativeActionButton>
          </view>
          <p v-if="application.reviewReason">{{ application.reviewReason }}</p>
          <NativeActionButton v-if="application.employer?.hasProof" class="mobile-link" @click="download">下载经营证明</NativeActionButton>
          <h3 class="mobile-card-subtitle">审核历史</h3>
          <ol class="mobile-history">
            <li v-for="(event, index) in application.history" :key="index" class="mobile-history-item">
              <strong>{{ qualificationLabels[event.status] }}</strong>
              <time :datetime="event.at" class="mobile-history-time">{{ timeLabel(event.at) }}</time>
              <p v-if="event.reason" class="mobile-history-reason">{{ event.reason }}</p>
            </li>
          </ol>
          <navigator v-if="application.status === 'RETURNED'" class="mobile-primary"
            url="/pages/register/index?mode=resubmit" open-type="redirect">补交资料</navigator>
          <navigator v-if="application.status === 'APPROVED'" class="mobile-primary"
            url="/pages/dashboard/index"
            open-type="redirect">返回工作台</navigator>
          <template v-if="application.type === 'STUDENT' && application.status === 'APPROVED'">
            <navigator class="mobile-link" url="/pages/attendance/index">我的考勤</navigator>
            <navigator class="mobile-link" url="/pages/work-hours/index">我的工时</navigator>
            <navigator class="mobile-link" url="/pages/settlements/index">个人结算</navigator>
          </template>
        </template>
        <NativeActionButton class="mobile-link" :disabled="loggingOut" @click="logout">退出登录</NativeActionButton>
        <navigator class="mobile-link" url="/pages/messages/index">查看消息</navigator>
      </view>
    </main>
  </view>
</template>
