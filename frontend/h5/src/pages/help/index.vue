<script setup lang="ts">
import { onHide, onShow } from '@dcloudio/uni-app'
import { currentUser, ApiError, errorMessage, type SessionUser } from '@xiaofeng/api'
import { ref } from 'vue'
import HelpCenter from '../../../../shared/src/HelpCenter.vue'
import type { Action } from '../../../../shared/src/help'

const actor = ref<SessionUser>()
const help = ref<{ stop: () => void }>()
const error = ref('')
function report(failure: unknown) {
  if (failure instanceof ApiError && failure.code === 'UNAUTHENTICATED') uni.reLaunch({ url: '/pages/login/index' })
  if (failure instanceof ApiError && failure.code === 'QUALIFICATION_REQUIRED') uni.navigateTo({ url: '/pages/qualification/index' })
  return errorMessage(failure)
}

function visit(type: Action['type'], id = '') {
  const value = encodeURIComponent(id)
  const paths = {
    POSTS: 'jobs/index?postId=' + value,
    MY_HOURS: 'work-hours/index?month=' + value,
    UNIT_HOURS: 'employer-work-hours/index?status=PENDING_UNIT&month=' + value,
    MAKEUP: actor.value?.roles.includes('STUDENT') ? 'attendance/index' : 'employer-shifts/index?todo=MAKEUP_REVIEW',
  }
  uni.navigateTo({ url: '/pages/' + paths[type] })
}
onHide(() => help.value?.stop())
onShow(async () => {
  error.value = ''
  try { actor.value = (await currentUser()).data }
  catch (failure) { actor.value = undefined; error.value = report(failure) }
})
</script>

<template>
  <view class="mobile-page">
    <view class="mobile-header"><navigator url="/pages/dashboard/index" open-type="redirect">返回首页</navigator><h1>帮助中心</h1></view>
    <main class="mobile-content">
      <p v-if="error" role="alert">{{ error }}</p>
      <HelpCenter v-if="actor" :key="actor.accountId" ref="help" :actor="actor" :report="report" @visit="visit" />
    </main>
  </view>
</template>
